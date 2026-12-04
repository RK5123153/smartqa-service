package com.smartqa.retrieval.service;

import com.smartqa.common.api.ProjectionRequest;
import com.smartqa.common.support.KnowledgeMetadata;
import com.smartqa.retrieval.domain.mapper.KgDocumentMapper;
import com.smartqa.retrieval.support.EmbeddingClient;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.stereotype.Service;

/**
 * 投影服务 —— <b>检索侧索引的唯一写者</b>。
 *
 * <p>向量表、ES 索引、读模型三样东西都在这个服务里写,而且在<b>同一个库</b>里,
 * 所以「向量写成功但 ES 没写成功」这种半截状态只可能发生在服务内部,
 * 而不会横跨两个服务 —— 一致性的边界被收窄了。
 *
 * <p>⚠️ <b>knowledge 服务不碰这三样东西</b>:它切完块就调
 * {@code RetrievalClient#upsertProjection}。以前单体里这段逻辑在
 * {@code MdVectorizeService} 里,双写失败只记一行日志就过去了;
 * 现在失败会直接抛回调用方,调用方能明确知道「这个文件的向量没写进去」。
 */
@Service
@Slf4j
public class ProjectionService {

    /** 向量库(PGvector) */
    private final VectorStore vectorStore;

    /** ES 关键词召回那一路 */
    private final EsChunkService esChunkService;

    /** 读模型 —— 检索侧的文件投影 */
    private final KgDocumentMapper kgDocumentMapper;

    /** 嵌入客户端(拿单请求条数上限) */
    private final EmbeddingClient embeddingClient;

    /** 一次写多少块(一次 = 一次上游 embedding 请求 + 一次心跳) */
    private final int embeddingBatchSize;

    public ProjectionService(VectorStore vectorStore, EsChunkService esChunkService,
                             KgDocumentMapper kgDocumentMapper, EmbeddingClient embeddingClient,
                             com.smartqa.common.config.CustomerServiceProperties properties) {
        this.vectorStore = vectorStore;
        this.esChunkService = esChunkService;
        this.kgDocumentMapper = kgDocumentMapper;
        this.embeddingClient = embeddingClient;
        // ⚠️ 别超过厂商的单请求条数上限:百炼实测 10 条,11 条直接 400
        this.embeddingBatchSize = Math.clamp(
                properties.getEmbedding().getBatchSize(), 1, embeddingClient.maxBatchSize());
    }

    /**
     * 写投影 —— 向量表 + ES 索引 + 读模型。
     *
     * <p>⚠️ <b>先删后写</b>:块的文档 ID 是确定性的(文件 ID + 块序号 算出来的 UUID),
     * 向量库按主键 upsert —— 新块会覆盖同序号的旧块,
     * <b>但旧块比新块多出来的那几条会永远留在向量表里</b>
     * (改了切分参数重新向量化时:老切法 23 块、新切法 20 块,
     * 第 21~23 块是老内容,照样被检索到、照样被当成引用出处给用户看)。
     */
    public void upsert(ProjectionRequest request) {
        if (request == null || request.chunks() == null || request.chunks().isEmpty()) {
            // 空文件:没有内容可投影,把旧的清掉(「文件里已经没有的内容不该被检索到」)
            delete(request == null ? null : request.mdStorageId());
            if (request != null) {
                kgDocumentMapper.upsert(request.mdStorageId(), request.kbId(),
                        KgDocumentMapper.STATUS_COMPLETED, 0, 0, request.embeddingModel(),
                        request.fileName());
            }
            log.info("[projection] 文件 {} 没有内容,只清旧投影", request == null ? null : request.mdStorageId());
            return;
        }

        List<Document> documents = new ArrayList<>(request.chunks().size());
        for (ProjectionRequest.ChunkPayload chunk : request.chunks()) {
            documents.add(toDocument(request, chunk));
        }

        // ── 先删旧向量(见上面的注释:这是不能省的一步)──────────
        try {
            vectorStore.delete(new FilterExpressionBuilder()
                    .eq(KnowledgeMetadata.MD_STORAGE_ID, request.mdStorageId()).build());
        } catch (Exception e) {
            // ⚠️ 删旧向量失败不能中断整个投影:那样新向量写不进去,文件反而彻底查不到。
            //    继续往下写 —— 顶多多留几条旧块,比整个文件不可检索强。
            log.warn("[projection] 删旧向量失败,fileId={}: {}", request.mdStorageId(), e.getMessage());
        }

        // ── 写向量(分批:一批 = 一次上游 embedding 请求)─────────
        int written = 0;
        for (int from = 0; from < documents.size(); from += embeddingBatchSize) {
            int to = Math.min(documents.size(), from + embeddingBatchSize);
            // ⚠️ 向量库自己会调 embedding 模型并 upsert(按文档 ID 覆盖),
            //    同一份文件重跑一次不会多出一份重复向量
            vectorStore.add(documents.subList(from, to));
            written += (to - from);
        }

        // ── 双写 ES(关键词召回那一路)──────────────────────────
        // ⚠️ 放在向量写完之后:ES 只是「多一路」,它挂了不该让已经写好的向量作废。
        //    失败只记日志 —— 文件照样标记完成,只是关键词那一路暂时没有它。
        writeToEs(request.mdStorageId(), documents);

        // ── 写读模型(检索侧的「文件投影」)─────────────────────
        //    ⚠️ 和向量在同一个库:读模型是「这个文件在我这儿是可检索的」这件事的凭证,
        //    检索时的存活校验就靠它 —— 不再回 knowledge 查状态,也就没有循环依赖了。
        kgDocumentMapper.upsert(request.mdStorageId(), request.kbId(),
                KgDocumentMapper.STATUS_COMPLETED, documents.size(), written,
                request.embeddingModel(), request.fileName());

        log.info("[projection] 文件 {} 投影完成:{} 块 / {} 向量", request.mdStorageId(),
                documents.size(), written);
    }

    /**
     * 删投影 —— 向量、ES、读模型一起清。
     */
    public void delete(Long mdStorageId) {
        if (mdStorageId == null) {
            return;
        }
        try {
            vectorStore.delete(new FilterExpressionBuilder()
                    .eq(KnowledgeMetadata.MD_STORAGE_ID, mdStorageId).build());
        } catch (Exception e) {
            log.warn("[projection] 删向量失败,fileId={}: {}", mdStorageId, e.getMessage());
        }
        try {
            esChunkService.deleteByFileId(mdStorageId);
        } catch (Exception e) {
            // ⚠️ 这里也要抛出去:文件已经在 knowledge 那边删了,ES 里却还留着它的块 ——
            //    检索时 ES 那一路照样能搜到「已经不存在的文件」的内容。
            //    抛出去 → 上游 MQ 重试 → 整个删除重来一遍(删除是幂等的)。
            log.warn("[projection] 删 ES 失败,抛出去让上游重试,fileId={}", mdStorageId, e.getMessage());
            throw new IllegalStateException("删 ES 失败,fileId=" + mdStorageId, e);
        }
        kgDocumentMapper.markDeleted(mdStorageId);
        log.info("[projection] 文件 {} 的投影已删除", mdStorageId);
    }

    /**
     * ES 双写 —— 先删旧块再写新块。
     *
     * <p>⚠️ <b>失败要抛出去,不能只记日志</b>:
     * 上游(knowledge)是靠<b>消费 MQ 消息</b>来干活的,这里抛出去 →
     * RocketMQ 重试 → 整条消息重放 → 投影重写。而这三步<b>全是幂等的</b>
     * (向量按主键 upsert、ES 按 _id 覆盖、读模型 ON CONFLICT 更新),
     * 所以重放多少次结果都一样。
     *
     * <p>⚠️ <b>为什么不能只记日志</b>:那样这个文件就永远缺了 ES 那一路 ——
     * 向量能搜到(语义相近),但精确词(型号、错误码)搜不到。用户会觉得
     * 「明明有这条知识,却搜不到」,而且**没有任何报错**能解释这件事。
     */
    private void writeToEs(Long mdStorageId, List<Document> documents) {
        try {
            esChunkService.deleteByFileId(mdStorageId);
            esChunkService.saveChunks(documents);
        } catch (Exception e) {
            log.error("[projection] ES 双写失败,抛出去让上游重试,fileId={}", mdStorageId, e);
            throw new IllegalStateException("ES 双写失败,fileId=" + mdStorageId, e);
        }
    }

    /**
     * 一个块 → 一个 {@link Document}(写进向量库的)。
     *
     * <p>⚠️ <b>文档 ID 是确定性的</b>(文件 ID + 块序号 算出来的 UUID):
     * 向量库按主键 upsert,同一份文件重跑一次写的是<b>同一行</b>(覆盖),
     * 不会插出两份一样的向量 —— 天然幂等。
     */
    private Document toDocument(ProjectionRequest request, ProjectionRequest.ChunkPayload chunk) {
        Map<String, Object> metadata = new HashMap<>();
        if (chunk.metadata() != null) {
            metadata.putAll(chunk.metadata());
        }
        // 兜底:调用方没带这几个键时,这里补上(检索侧的存活校验和知识库过滤靠它们)
        metadata.putIfAbsent(KnowledgeMetadata.MD_STORAGE_ID, request.mdStorageId());
        metadata.putIfAbsent(KnowledgeMetadata.EMBEDDING_MODEL, request.embeddingModel());
        if (request.kbId() != null) {
            metadata.putIfAbsent(KnowledgeMetadata.KB_ID, request.kbId());
        }
        metadata.put(KnowledgeMetadata.CHUNK_INDEX, chunk.index());
        return Document.builder()
                .id(deterministicId(request.mdStorageId(), chunk.index()))
                .text(chunk.text())
                .metadata(metadata)
                .build();
    }

    /**
     * 确定性 ID:同一个文件 + 同一个块序号,永远算出同一个 UUID。
     *
     * <p>⚠️ 用 UUID 而不是裸的「md-{id}-{序号}」:向量表的键是 uuid 类型。
     */
    private static String deterministicId(long mdStorageId, int chunkIndex) {
        String seed = "md:" + mdStorageId + ":" + chunkIndex;
        return UUID.nameUUIDFromBytes(seed.getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
    }
}
