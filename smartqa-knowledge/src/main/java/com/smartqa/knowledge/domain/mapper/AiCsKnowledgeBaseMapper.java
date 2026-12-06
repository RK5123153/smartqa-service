package com.smartqa.knowledge.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smartqa.knowledge.domain.dos.AiCsKnowledgeBaseDO;
import com.smartqa.knowledge.model.vo.customer.KnowledgeBaseDetailVO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 知识库 Mapper —— 对应表 {@code t_ai_cs_knowledge_base}。
 *
 * <p>继承 {@link BaseMapper} 拿通用的 insert / selectById / updateById / deleteById
 * (知识库的增删改走 {@code KnowledgeBaseService#create/update/delete}),
 * 下面那些是这张表特有的查询(列出全部、找默认知识库、统计名下文件)。
 *
 * <p>⚠️ <b>updateById 只更新非 null 字段</b>(MyBatis Plus 默认的 NOT_NULL 策略):
 * 所以「动态更新」的实现方式是「把要改的字段填进实体,没传的字段保持 null」——
 * 见 {@code KnowledgeBaseService#update}。
 */
public interface AiCsKnowledgeBaseMapper extends BaseMapper<AiCsKnowledgeBaseDO> {

    /**
     * 默认知识库的编码 —— 那一行是「请求没带知识库 ID 时」文件落地的归属。
     *
     * <p>⚠️ <b>用编码而不是写死 id</b>:id 是自增的,不同环境(开发库 / 生产库)
     * 很可能不是同一个值;而 {@code code = 'default'} 是约定好的,各环境一致。
     */
    String DEFAULT_KB_CODE = "default";

    /**
     * 列出启用中的知识库 —— 前端下拉框的选项就来自这里。
     */
    @Select("""
            SELECT id, code, name, description, embedding_model, enabled, create_time, update_time
              FROM t_ai_cs_knowledge_base
             WHERE enabled = true
             ORDER BY id
            """)
    List<AiCsKnowledgeBaseDO> selectEnabled();

    /**
     * 列出<b>全部</b>知识库(含停用的)—— 知识库管理页的列表。
     *
     * <p>⚠️ <b>和 {@link #selectEnabled} 的分工</b>:那个是「上传页下拉框的选项」
     * (只要启用中的);这个是「管理页的行」(停用的也要看得见,不然没法重新启用它)。
     */
    @Select("""
            SELECT id, code, name, description, embedding_model, enabled, create_time, update_time
              FROM t_ai_cs_knowledge_base
             ORDER BY id
            """)
    List<AiCsKnowledgeBaseDO> selectAll();

    /**
     * 列出全部知识库 + 每个库名下的文件统计 —— 一条 SQL 带出来,管理页的列表直接渲染。
     *
     * <p>⚠️ <b>统计口径和文件列表一致</b>:只数「未删除」的已入库文件
     * ({@code deleted = false});{@code kb_id IS NULL} 的老文件(没归到任何库的)
     * 对任何库都不算数 —— 和检索侧的 {@code selectAliveIds} 一个口径。
     *
     * <p>⚠️ <b>LEFT JOIN + FILTER 而不是子查询</b>:子查询每个库一趟扫描,
     * 库多了列表接口会变慢;JOIN 一次扫完,GROUP BY 按库汇总。
     */
    @Select("""
            SELECT kb.id,
                   kb.code,
                   kb.name,
                   kb.description,
                   kb.embedding_model,
                   kb.enabled,
                   kb.create_time,
                   kb.update_time,
                   count(f.id) FILTER (WHERE f.deleted = false)                        AS file_count,
                   COALESCE(sum(f.chunk_count) FILTER (WHERE f.deleted = false), 0)   AS chunk_count,
                   COALESCE(sum(f.vector_count) FILTER (WHERE f.deleted = false), 0)  AS vector_count
              FROM t_ai_cs_knowledge_base kb
              LEFT JOIN t_ai_customer_service_md_storage f ON f.kb_id = kb.id
             GROUP BY kb.id
             ORDER BY kb.id
            """)
    List<KnowledgeBaseDetailVO> selectAllWithStats();

    /**
     * 查单个知识库 + 它名下的文件统计 —— 详情接口用(统计口径同 {@link #selectAllWithStats})。
     *
     * @param kbId 知识库 ID
     * @return 详情(带统计);知识库不存在时返回 null
     */
    @Select("""
            SELECT kb.id,
                   kb.code,
                   kb.name,
                   kb.description,
                   kb.embedding_model,
                   kb.enabled,
                   kb.create_time,
                   kb.update_time,
                   count(f.id) FILTER (WHERE f.deleted = false)                        AS file_count,
                   COALESCE(sum(f.chunk_count) FILTER (WHERE f.deleted = false), 0)   AS chunk_count,
                   COALESCE(sum(f.vector_count) FILTER (WHERE f.deleted = false), 0)  AS vector_count
              FROM t_ai_cs_knowledge_base kb
              LEFT JOIN t_ai_customer_service_md_storage f ON f.kb_id = kb.id
             WHERE kb.id = #{kbId}
             GROUP BY kb.id
            """)
    KnowledgeBaseDetailVO selectDetailWithStats(@Param("kbId") long kbId);

    /**
     * 数这个知识库名下的文件 —— <b>已入库的 + 还在传的</b>都算。
     *
     * <p>⚠️ <b>为什么要连「还在传的」一起数</b>:大文件传一半时,上传会话
     * ({@code t_ai_customer_service_file_storage})已经指向这个库了。
     * 只数已入库的就删库,那些会话会变成孤儿(合并时文件落进一个不存在的库)。
     *
     * <p>⚠️ <b>上传会话只数「没合并完」的</b>({@code md_storage_id IS NULL}):
     * 合并完的会话,它的文件已经算在已入库那份里了,再数一遍就是双倍。
     *
     * @param kbId 知识库 ID
     * @return 名下文件总数(0 = 可以放心删)
     */
    @Select("""
            SELECT (
                SELECT count(*) FROM t_ai_customer_service_md_storage
                 WHERE kb_id = #{kbId} AND deleted = false
            ) + (
                SELECT count(*) FROM t_ai_customer_service_file_storage
                 WHERE kb_id = #{kbId} AND deleted = false AND md_storage_id IS NULL
            )
            """)
    long countFilesUnderKb(@Param("kbId") long kbId);

    /**
     * 查默认知识库的 ID —— 请求没带知识库 ID 时,文件落到它名下。
     */
    @Select("""
            SELECT id
              FROM t_ai_cs_knowledge_base
             WHERE code = #{code}
             LIMIT 1
            """)
    Long selectIdByCode(@Param("code") String code);

    /**
     * 默认知识库不存在时**补建一行**。
     *
     * <p>⚠️ <b>为什么要有这个</b>:默认知识库是<b>系统的基础数据</b>,不该指望人工先建好。
     * 缺了它的时候,上传的文件会落成「无归属」(kb_id = NULL)——
     * 而按知识库过滤的检索口径是「文件必须恰好属于一个库」,
     * 于是那些文件<b>从此再也查不到</b>(静默丢数据,没有任何报错)。
     *
     * <p>⚠️ <b>用 ON CONFLICT 而不是「先查再插」</b>:两个进程同时启动时会插出两行。
     *
     * <p>⚠️ <b>不要在 SQL 里 RETURNING id</b>:MyBatis 的 {@code @Insert} 对
     * {@code RETURNING} 的结果映射并不可靠(实测拿回来是 -1,也就是影响行数)。
     * 所以这里只管「把行建出来」,ID 由调用方再查一次(见
     * {@code KnowledgeBaseService#defaultKbId})。
     *
     * @param code 默认知识库的编码
     * @param name 默认知识库的名称
     * @return 影响行数
     */
    @Insert("""
            INSERT INTO t_ai_cs_knowledge_base (code, name, description, enabled)
            VALUES (#{code}, #{name}, '系统默认知识库(自动创建)', true)
            ON CONFLICT (code) DO UPDATE SET enabled = true
            """)
    int insertDefaultIfAbsent(@Param("code") String code,
                              @Param("name") String name);
}
