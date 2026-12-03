package com.smartqa.knowledge.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.smartqa.common.MybatisTestSupport;
import com.smartqa.common.config.CustomerServiceProperties;
import com.smartqa.common.support.KnowledgeMetadata;
import com.smartqa.knowledge.domain.dos.AiCustomerServiceMdStorageDO;
import com.smartqa.knowledge.domain.mapper.AiCustomerServiceMdStorageMapper;
import com.smartqa.knowledge.domain.mapper.AiCustomerServiceFileStorageMapper;
import com.smartqa.knowledge.domain.mapper.AiCsKnowledgeBaseMapper;
import com.smartqa.knowledge.domain.mapper.CustomerServiceFileListMapper;
import com.smartqa.knowledge.domain.mapper.FileChunkInfoMapper;
import com.smartqa.knowledge.support.MarkdownChunker;
import com.smartqa.knowledge.support.MarkdownFileStore;
import com.smartqa.knowledge.support.MarkdownReader;
import com.smartqa.knowledge.support.KnowledgeDocumentReader;
import com.smartqa.knowledge.support.StubRetrievalClient;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link MdVectorizeService} 的单元测试 —— 钉住「切块 → 交给检索服务写投影」这一段。
 *
 * <p>⚠️ <b>拆成微服务之后,这个类不再碰向量库</b>:向量表和 ES 索引归 retrieval 服务独占,
 * knowledge 这边只负责「读文件 → 切块 → 交出去」。
 * 所以这里断言的是<b>「投影 API 被调用了,而且交出去的块是对的」</b>;
 * 「向量写进去没有」「重跑会不会留孤儿向量」那些断言搬到了 retrieval 服务的
 * {@code ProjectionServiceTests}。
 */
class MdVectorizeServiceTests {

    @TempDir
    static Path tempDir;

    private static SqlSessionFactory factory;

    /** 造出来的文件 ID(用例结束要清掉) */
    private final List<Long> createdIds = new ArrayList<>();

    /** 检索服务桩 —— 断言「投影有没有交出去、交的什么」靠它 */
    private StubRetrievalClient retrievalClient;

    @BeforeAll
    static void setUp() throws Exception {
        factory = MybatisTestSupport.sessionFactory(
                AiCustomerServiceMdStorageMapper.class,
                AiCustomerServiceFileStorageMapper.class,
                CustomerServiceFileListMapper.class,
                FileChunkInfoMapper.class,
                AiCsKnowledgeBaseMapper.class);
    }

    @AfterEach
    void cleanUp() {
        if (createdIds.isEmpty()) {
            return;
        }
        try (SqlSession session = factory.openSession()) {
            for (Long id : createdIds) {
                session.getMapper(AiCustomerServiceMdStorageMapper.class)
                        .delete(new LambdaQueryWrapper<AiCustomerServiceMdStorageDO>()
                                .eq(AiCustomerServiceMdStorageDO::getId, id));
            }
            session.commit();
        } finally {
            createdIds.clear();
        }
    }

    @Test
    @DisplayName("领任务 → 「待处理」变「向量化中」,且不会重复领")
    void claimTasks() throws IOException {
        long id = createMdFile("退款政策:购买后 7 天内可以无理由退款。");
        try (SqlSession session = factory.openSession()) {
            MdVectorizeService service = service(session);

            List<Long> claimed = service.claimTasks(10);
            assertTrue(claimed.contains(id), "刚建的文件该被领走");

            session.commit();
            // 再领一次:状态已经是「向量化中」,不该再被领走
            List<Long> again = service.claimTasks(10);
            assertFalse(again.contains(id), "已经领走的文件不该被重复领");
        }
    }

    @Test
    @DisplayName("向量化 → 投影交给检索服务,状态变「已完成」,并回写块数")
    void vectorize() throws IOException {
        long id = createMdFile("""
                # 退款政策

                购买后 7 天内可以无理由退款。

                # 发票

                下单后 30 天内可以申请开票。
                """);
        try (SqlSession session = factory.openSession()) {
            MdVectorizeService service = service(session);
            service.claimTasks(10);
            session.commit();

            service.vectorize(id);
            session.commit();

            // ⚠️ 投影交出去了,块的内容也得是对的
            assertTrue(retrievalClient.upserted().contains(id), "投影应该交给检索服务");
            assertTrue(retrievalClient.lastRequest().chunks().size() >= 2,
                    "两个小节应该切出至少 2 块,实际 "
                            + retrievalClient.lastRequest().chunks().size());
            assertTrue(retrievalClient.lastRequest().chunks().get(0).text().contains("退款"),
                    "第一块应该是「退款政策」那段");

            AiCustomerServiceMdStorageDO record = session.getMapper(AiCustomerServiceMdStorageMapper.class)
                    .selectById(id);
            assertEquals(AiCustomerServiceMdStorageMapper.STATUS_COMPLETED, record.getStatus(),
                    "文件状态应该是「已完成」");
            assertTrue(record.getChunkCount() > 0, "块数应该回写");
            assertTrue(record.getVectorCount() > 0, "向量数应该回写");
        }
    }

    @Test
    @DisplayName("块的元数据里带上文件 ID 和知识库 ID —— 检索侧的过滤就靠它们")
    void chunkMetadataCarriesFileAndKb() throws IOException {
        long id = createMdFile("# 标题\n\n这一段是正文,长度足够被切出来。");
        try (SqlSession session = factory.openSession()) {
            MdVectorizeService service = service(session);
            service.claimTasks(10);
            session.commit();
            service.vectorize(id);
            session.commit();

            var metadata = retrievalClient.lastRequest().chunks().get(0).metadata();
            assertEquals(id, metadata.get(KnowledgeMetadata.MD_STORAGE_ID), "元数据里要有文件 ID");
        }
    }

    @Test
    @DisplayName("空文件 → 清掉旧投影,状态算「已完成」(不是失败)")
    void emptyFileClearsProjection() throws IOException {
        long id = createMdFile("   \n\n  ");
        try (SqlSession session = factory.openSession()) {
            MdVectorizeService service = service(session);
            service.claimTasks(10);
            session.commit();

            service.vectorize(id);
            session.commit();

            assertTrue(retrievalClient.deleted().contains(id), "空文件要把旧投影清掉");
            AiCustomerServiceMdStorageDO record = session.getMapper(AiCustomerServiceMdStorageMapper.class)
                    .selectById(id);
            assertEquals(AiCustomerServiceMdStorageMapper.STATUS_COMPLETED, record.getStatus());
        }
    }

    /** 造一条文件记录(带一个真的落在磁盘上的 .md 文件) */
    private long createMdFile(String content) throws IOException {
        String newFileName = "test-" + UUID.randomUUID() + ".md";
        String relativePath = "2025/11/" + newFileName;
        Path target = tempDir.resolve(relativePath);
        Files.createDirectories(target.getParent());
        Files.write(target, content.getBytes(StandardCharsets.UTF_8));

        try (SqlSession session = factory.openSession()) {
            AiCustomerServiceMdStorageDO record = AiCustomerServiceMdStorageDO.builder()
                    .originalFileName("测试.md")
                    .newFileName(newFileName)
                    .filePath(relativePath)
                    .fileSize((long) content.getBytes(StandardCharsets.UTF_8).length)
                    .fileHash("hash-" + UUID.randomUUID())
                    .status(AiCustomerServiceMdStorageMapper.STATUS_PENDING)
                    .deleted(false)
                    .build();
            session.getMapper(AiCustomerServiceMdStorageMapper.class).insert(record);
            session.commit();
            createdIds.add(record.getId());
            return record.getId();
        }
    }

    /** 造一个 service(检索服务用桩) */
    private MdVectorizeService service(SqlSession session) {
        CustomerServiceProperties properties = new CustomerServiceProperties();
        properties.setMdStoragePath(tempDir.toString());
        properties.getEmbedding().setDimensions(1024);
        properties.getEmbedding().setModel("stub-model");
        properties.getVectorize().setChunkTokens(200);
        properties.getVectorize().setChunkOverlapChars(20);
        properties.getVectorize().setMinChunkChars(20);
        retrievalClient = new StubRetrievalClient();
        return new MdVectorizeService(
                session.getMapper(AiCustomerServiceMdStorageMapper.class),
                new MarkdownFileStore(properties),
                // ⚠️ 读取器按扩展名选 Reader(Markdown / PDF / Word / TXT),
                //    这里给它一个真的 MarkdownReader —— 测试造的文件都是 .md
                new KnowledgeDocumentReader(new MarkdownReader()),
                new MarkdownChunker(properties),
                retrievalClient,
                properties,
                "api");
    }
}
