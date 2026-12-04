package com.smartqa.knowledge.domain.mapper;

import com.smartqa.knowledge.domain.dos.AiCsKnowledgeBaseDO;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Select;

/**
 * 知识库 Mapper —— 读 {@code t_ai_cs_knowledge_base}。
 *
 * <p>⚠️ <b>这张表是只读的</b>:知识库的增删改不在本项目里做
 * (那是运营后台的事),这里只提供「列出可用的知识库」和「找默认知识库」两个查询。
 */
public interface AiCsKnowledgeBaseMapper {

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
     * 查默认知识库的 ID —— 请求没带知识库 ID 时,文件落到它名下。
     */
    @Select("""
            SELECT id
              FROM t_ai_cs_knowledge_base
             WHERE code = #{code}
             LIMIT 1
            """)
    Long selectIdByCode(@org.apache.ibatis.annotations.Param("code") String code);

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
    int insertDefaultIfAbsent(@org.apache.ibatis.annotations.Param("code") String code,
                              @org.apache.ibatis.annotations.Param("name") String name);
}
