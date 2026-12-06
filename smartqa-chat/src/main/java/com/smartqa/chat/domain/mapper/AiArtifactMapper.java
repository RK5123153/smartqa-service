package com.smartqa.chat.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smartqa.chat.domain.dos.AiArtifactDO;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 产物 Mapper —— 对应表 {@code t_ai_artifact}(库 pg_chat)。
 *
 * <p>继承 {@link BaseMapper} 拿通用的 insert / selectById / updateById,
 * 下面那些是这张表特有的查询(列表、按来源三元组定位、墓碑删除、版本数自增)。
 *
 * <p>⚠️ <b>没有 XML mapper</b>:SQL 写在 Java 文本块(''' ''')+ {@code @Select}/{@code @Update} 里。
 *
 * <p>⚠️ <b>列表过滤的两个可空参数都必须 CAST</b>:
 * MyBatis 给 null 参数发的是「类型未定」,PostgreSQL 靠 CAST 推类型 ——
 * 没有 CAST 的话 PG 报 {@code could not determine data type of parameter}。
 *
 * <p>⚠️ <b>扩展名过滤用 JSON 参数,不用 {@code <foreach>}</b>:
 * 注解里的 {@code <script>} + {@code <foreach>} 是出了名的坑(MyBatis 只有在字符串
 * 正好以 {@code <script>} 开头时才走 XML 解析),本项目的既有约定是
 * 「普通占位符 + {@code jsonb_array_elements}」。
 *
 * <p>⚠️ <b>这里必须用 {@code jsonb_array_elements_text},不能用 {@code jsonb_array_elements}</b>:
 * 后者返回的是 jsonb,再 {@code ::text} 转出来的是 <b>带引号的 JSON 文本</b>
 * ({@code "pdf"},不是 {@code pdf})—— 拿去和 {@code file_type} 比,永远比不中,
 * 表现是「按扩展名过滤 → 一条都查不出来」。{@code jsonb_array_elements_text}
 * 直接返回不带引号的文本。
 *
 * <p>⚠️ <b>count 查询的过滤条件必须和列表查询一字不差</b>:
 * 少一个 → 前端分页条上写「共 30 条」,翻到底只有 8 条。
 */
public interface AiArtifactMapper extends BaseMapper<AiArtifactDO> {

    /**
     * 列产物 —— 列表接口(B-1)用。
     *
     * <p>排序固定 {@code create_time DESC, id DESC}:同一秒插入的靠 id 稳住顺序,
     * 翻页时不会出现「同一条记录在第 1 页和第 2 页各出现一次」。
     *
     * @param keyword       文件名子串(大小写不敏感);null = 不过滤
     * @param fileTypesJson 扩展名白名单的 JSON 数组文本(比如 {@code ["pdf","docx"]});null = 不过滤
     * @param limit         一页多少条
     * @param offset        跳过多少条
     */
    @Select("""
            SELECT * FROM t_ai_artifact
             WHERE deleted = false
               AND (CAST(#{keyword} AS text) IS NULL
                    OR strpos(lower(file_name), lower(#{keyword})) > 0)
               AND (CAST(#{fileTypes} AS text) IS NULL
                    OR file_type IN (
                        SELECT lower(x)
                          FROM jsonb_array_elements_text(CAST(#{fileTypes} AS jsonb)) AS x
                    ))
             ORDER BY create_time DESC, id DESC
             LIMIT #{limit} OFFSET #{offset}
            """)
    List<AiArtifactDO> listArtifacts(@Param("keyword") String keyword,
                                     @Param("fileTypes") String fileTypesJson,
                                     @Param("limit") int limit,
                                     @Param("offset") long offset);

    /**
     * 数一共有多少条 —— 列表分页要拿总数。
     *
     * <p>⚠️ <b>过滤条件必须和 {@link #listArtifacts} 一字不差</b>,否则总数和翻页内容对不上。
     *
     * @param keyword       文件名子串;null = 不过滤
     * @param fileTypesJson 扩展名白名单的 JSON 数组文本;null = 不过滤
     */
    @Select("""
            SELECT count(*) FROM t_ai_artifact
             WHERE deleted = false
               AND (CAST(#{keyword} AS text) IS NULL
                    OR strpos(lower(file_name), lower(#{keyword})) > 0)
               AND (CAST(#{fileTypes} AS text) IS NULL
                    OR file_type IN (
                        SELECT lower(x)
                          FROM jsonb_array_elements_text(CAST(#{fileTypes} AS jsonb)) AS x
                    ))
            """)
    long countArtifacts(@Param("keyword") String keyword,
                        @Param("fileTypes") String fileTypesJson);

    /**
     * 按产物独立 id 取一条<b>未删除</b>的记录。
     *
     * <p>⚠️ <b>为什么不用 {@code selectById}</b>:MyBatis Plus 的 {@code selectById} 不认
     * {@code deleted} 标记,软删过的行照样查得出来 —— 删掉的东西还能被下载,是实实在在的漏洞。
     */
    @Select("""
            SELECT * FROM t_ai_artifact
             WHERE id = #{id} AND deleted = false
            """)
    AiArtifactDO selectAliveById(@Param("id") long id);

    /**
     * 按来源三元组取一条<b>未删除</b>的记录 —— 兼容旧的寻址方式(会话 + 消息 + 序号)。
     */
    @Select("""
            SELECT * FROM t_ai_artifact
             WHERE session_id = #{sessionId}
               AND message_id = #{messageId}
               AND artifact_idx = #{artifactIdx}
               AND deleted = false
             ORDER BY id DESC
             LIMIT 1
            """)
    AiArtifactDO selectAliveBySource(@Param("sessionId") String sessionId,
                                     @Param("messageId") String messageId,
                                     @Param("artifactIdx") int artifactIdx);

    /**
     * 按来源三元组列出<b>未删除</b>的记录 —— 删除时用(要拿到文件名回给前端)。
     *
     * <p>⚠️ <b>用列表而不是取一条</b>:历史上同一份文件可能被拆成多行,
     * 按三元组删一次要全删掉,回给前端的文件名取第一行的。
     */
    @Select("""
            SELECT * FROM t_ai_artifact
             WHERE session_id = #{sessionId}
               AND message_id = #{messageId}
               AND artifact_idx = #{artifactIdx}
               AND deleted = false
             ORDER BY id ASC
            """)
    List<AiArtifactDO> listBySource(@Param("sessionId") String sessionId,
                                    @Param("messageId") String messageId,
                                    @Param("artifactIdx") int artifactIdx);

    /**
     * 按存储路径取一条<b>未删除</b>的记录 —— 「同源文件合并版本数」的依据:
     * 同一份文件被再次产出时,合并到同一行上(版本数 +1),而不是新开一行。
     */
    @Select("""
            SELECT * FROM t_ai_artifact
             WHERE source_path = #{sourcePath} AND deleted = false
             ORDER BY id DESC
             LIMIT 1
            """)
    AiArtifactDO selectAliveBySourcePath(@Param("sourcePath") String sourcePath);

    /**
     * 墓碑删除(按独立 id)—— <b>不物理删行</b>。
     *
     * <p>⚠️ <b>为什么是墓碑而不是物理删</b>:WeKnora 也是这么做的(行保留、{@code deleted_at} 置位,
     * 字节由 GC 回收、路径故意保留以便 GC 重试)。物理删了行就再也查不出「这个文件曾经存在过」,
     * 也就没法统计、没法追责。
     *
     * @return 影响行数(1 = 删掉了;0 = 本来就不存在 / 已经删过)
     */
    @Update("""
            UPDATE t_ai_artifact
               SET deleted = true,
                   deleted_time = now(),
                   update_time = now()
             WHERE id = #{id} AND deleted = false
            """)
    int softDeleteById(@Param("id") long id);

    /**
     * 墓碑删除(按来源三元组)—— 兼容旧的寻址方式。
     *
     * <p>⚠️ <b>删的是「同一个源文件」的全部历史版本</b>:一行就是一份源文件,
     * 它的 N 次产出记在 {@code version_count} 里 —— 删掉这一行,那些版本一起没了
     * (和 WeKnora 的语义一致)。
     */
    @Update("""
            UPDATE t_ai_artifact
               SET deleted = true,
                   deleted_time = now(),
                   update_time = now()
             WHERE session_id = #{sessionId}
               AND message_id = #{messageId}
               AND artifact_idx = #{artifactIdx}
               AND deleted = false
            """)
    int softDeleteBySource(@Param("sessionId") String sessionId,
                           @Param("messageId") String messageId,
                           @Param("artifactIdx") int artifactIdx);

    /**
     * 版本数 +1 —— 同一份源文件又被产出一次时调用。
     *
     * <p>⚠️ <b>「先查再插」是不行的</b>:两个请求同时产出同一份文件,都会查到「没有这一行」,
     * 然后各插一行 —— 库里就有两份一模一样的产物。这里用 UPDATE 原子地加版本数,
     * 查不到行的那条路才走插入。
     *
     * @return 影响行数(0 = 没有这一行,调用方应该走插入)
     */
    @Update("""
            UPDATE t_ai_artifact
               SET version_count = version_count + 1,
                   update_time = now()
             WHERE id = #{id} AND deleted = false
            """)
    int bumpVersionCount(@Param("id") long id);
}
