package com.smartqa.retrieval.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smartqa.retrieval.domain.dos.KgDocumentDO;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 读模型 mapper —— 检索侧「文件在我这儿的投影」。
 *
 * <p>⚠️ <b>这个 mapper 只碰 {@code t_kg_document}</b>:检索服务不碰 knowledge 的文件表
 * (那是别人的数据,跨服务直连别人的库是微服务里最典型的反模式)。
 */
@Mapper
public interface KgDocumentMapper extends BaseMapper<KgDocumentDO> {

    /** 状态:已完成 */
    int STATUS_COMPLETED = 2;

    /**
     * 查一批文件里「在我这儿还活着」的 ID —— 没删、已完成、知识库对得上。
     *
     * <p>⚠️ <b>用 JSON 参数而不是 {@code <foreach>}</b>:注解里的 {@code <script>} + {@code <foreach>}
     * 是出了名的坑(MyBatis 只有在字符串正好以 {@code <script>} 开头时才走 XML 解析)。
     *
     * @param idsJson        文件 ID 数组的 JSON 文本
     * @param kbId           知识库 ID;null = 不按知识库过滤(查全部)
     * @param completedStatus 「已完成」的状态码
     */
    @Select("""
            SELECT md_storage_id FROM t_kg_document
             WHERE deleted = false
               AND status = #{completedStatus}
               AND md_storage_id IN (
                     SELECT (j::text)::bigint
                       FROM jsonb_array_elements(CAST(#{idsJson} AS jsonb)) AS j
                   )
               AND (CAST(#{kbId} AS bigint) IS NULL OR kb_id = CAST(#{kbId} AS bigint))
            """)
    List<Long> selectAliveIds(@Param("idsJson") String idsJson,
                              @Param("kbId") Long kbId,
                              @Param("completedStatus") int completedStatus);

    /**
     * 写投影 —— 有则更新,没有则插入。
     *
     * <p>⚠️ <b>用 ON CONFLICT 而不是「先查再插」</b>:两个动作之间有缝,
     * 并发写同一个文件时可能插出两行。ON CONFLICT 是原子的。
     */
    @Insert("""
            INSERT INTO t_kg_document (id, md_storage_id, kb_id, status, chunk_count, vector_count,
                                       embedding_model, file_name, deleted, create_time, update_time)
            VALUES (nextval('t_kg_document_id_seq'), #{mdStorageId}, #{kbId}, #{status},
                    #{chunkCount}, #{vectorCount}, #{embeddingModel}, #{fileName},
                    false, now(), now())
            ON CONFLICT (md_storage_id) WHERE deleted = false
            DO UPDATE SET kb_id = EXCLUDED.kb_id,
                          status = EXCLUDED.status,
                          chunk_count = EXCLUDED.chunk_count,
                          vector_count = EXCLUDED.vector_count,
                          embedding_model = EXCLUDED.embedding_model,
                          file_name = EXCLUDED.file_name,
                          update_time = now()
            """)
    @Options(flushCache = Options.FlushCachePolicy.TRUE)
    int upsert(@Param("mdStorageId") long mdStorageId,
               @Param("kbId") Long kbId,
               @Param("status") int status,
               @Param("chunkCount") int chunkCount,
               @Param("vectorCount") int vectorCount,
               @Param("embeddingModel") String embeddingModel,
               @Param("fileName") String fileName);

    /**
     * 逻辑删除投影 —— 文件被删时同步删掉。
     */
    @Update("""
            UPDATE t_kg_document
               SET deleted = true, update_time = now()
             WHERE md_storage_id = #{mdStorageId} AND deleted = false
            """)
    @Options(flushCache = Options.FlushCachePolicy.TRUE)
    int markDeleted(@Param("mdStorageId") long mdStorageId);
}
