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
 * <p>⚠️ <b>没有 XML mapper</b>:SQL 写在 Java 文本块 + {@code @Select}/{@code @Update} 里。
 *
 * <p>⚠️ <b>每个查询都必须带 {@code owner_user_id} 过滤</b>:不带就是「任何人可枚举 / 下载 / 删除
 * 全部产物」。归属对不上的行一律查不到(和「不存在」同一个码),不泄漏「它存在但不属于你」。
 *
 * <p>⚠️ <b>「同源」分组的判定在下面 5 处 SQL 里各写了一遍</b>(注解里既不能 {@code <include>},
 * 也塞不进文本块常量)。它是:<b>有来源三元组就按三元组,否则按存储路径,都没有就按自身 id</b>。
 * <b>改它必须 5 处一起改</b>,否则列表会把同一份文件的多个版本当成不同产物列出来。
 *
 * <p>⚠️ <b>列表的两个可空参数都必须 CAST</b>:MyBatis 给 null 参数发的是「类型未定」,
 * PostgreSQL 靠 CAST 推类型 —— 没有 CAST 的话 PG 报 {@code could not determine data type of parameter}。
 *
 * <p>⚠️ <b>扩展名过滤用 {@code jsonb_array_elements_text},不能用 {@code jsonb_array_elements}</b>:
 * 后者返回 jsonb,再 {@code ::text} 转出来的是<b>带引号的 JSON 文本</b>({@code "pdf"},不是 {@code pdf})——
 * 拿去和 {@code file_type} 比永远比不中,表现是「按扩展名过滤 → 一条都查不出来」。
 */
public interface AiArtifactMapper extends BaseMapper<AiArtifactDO> {

    /**
     * 列产物 —— 列表接口(B-1)用。<b>每个「同源」分组只返回最新那一行</b>。
     *
     * <p>⚠️ <b>{@code version_count} 是算出来的</b>(该分组的行数),不是读库里那一列 ——
     * 库里那一列在「每次产出新开一行」之后恒为 1,留着只是为了兼容老数据。
     *
     * @param keyword       文件名子串(大小写不敏感);null = 不过滤
     * @param fileTypesJson 扩展名白名单的 JSON 数组文本(比如 {@code ["pdf","docx"]});null = 不过滤
     * @param ownerUserId   当前登录用户;只返回归属他的产物
     * @param limit         一页多少条
     * @param offset        跳过多少条
     */
    @Select("""
            SELECT * FROM (
                SELECT a.id, a.session_id, a.session_title, a.message_id, a.artifact_idx, a.handle,
                       a.file_name, a.file_type, a.file_size, a.source_path,
                       COUNT(*) OVER (PARTITION BY
                           CASE
                             WHEN a.session_id IS NOT NULL AND a.message_id IS NOT NULL AND a.artifact_idx IS NOT NULL
                               THEN a.session_id || '|' || a.message_id || '|' || a.artifact_idx::text
                             ELSE COALESCE(a.source_path, a.id::text)
                           END) AS version_count,
                       a.owner_user_id, a.expires_at, a.deleted, a.deleted_time,
                       a.create_time, a.update_time,
                       ROW_NUMBER() OVER (PARTITION BY
                           CASE
                             WHEN a.session_id IS NOT NULL AND a.message_id IS NOT NULL AND a.artifact_idx IS NOT NULL
                               THEN a.session_id || '|' || a.message_id || '|' || a.artifact_idx::text
                             ELSE COALESCE(a.source_path, a.id::text)
                           END
                           ORDER BY a.create_time DESC, a.id DESC) AS version_rank
                  FROM t_ai_artifact a
                 WHERE a.deleted = false
                   AND a.owner_user_id = #{ownerUserId}
                   AND (CAST(#{keyword} AS text) IS NULL
                        OR strpos(lower(a.file_name), lower(#{keyword})) > 0)
                   AND (CAST(#{fileTypes} AS text) IS NULL
                        OR a.file_type IN (
                            SELECT lower(x)
                              FROM jsonb_array_elements_text(CAST(#{fileTypes} AS jsonb)) AS x
                        ))
            ) ranked
             WHERE version_rank = 1
             ORDER BY create_time DESC, id DESC
             LIMIT #{limit} OFFSET #{offset}
            """)
    List<AiArtifactDO> listArtifacts(@Param("keyword") String keyword,
                                     @Param("fileTypes") String fileTypesJson,
                                     @Param("ownerUserId") Long ownerUserId,
                                     @Param("limit") int limit,
                                     @Param("offset") long offset);

    /**
     * 数一共有多少条 —— 列表分页要拿总数。
     *
     * <p>⚠️ <b>过滤条件必须和 {@link #listArtifacts} 一字不差</b>,否则总数和翻页内容对不上。
     */
    @Select("""
            SELECT count(*) FROM (
                SELECT ROW_NUMBER() OVER (PARTITION BY
                           CASE
                             WHEN a.session_id IS NOT NULL AND a.message_id IS NOT NULL AND a.artifact_idx IS NOT NULL
                               THEN a.session_id || '|' || a.message_id || '|' || a.artifact_idx::text
                             ELSE COALESCE(a.source_path, a.id::text)
                           END
                           ORDER BY a.create_time DESC, a.id DESC) AS version_rank
                  FROM t_ai_artifact a
                 WHERE a.deleted = false
                   AND a.owner_user_id = #{ownerUserId}
                   AND (CAST(#{keyword} AS text) IS NULL
                        OR strpos(lower(a.file_name), lower(#{keyword})) > 0)
                   AND (CAST(#{fileTypes} AS text) IS NULL
                        OR a.file_type IN (
                            SELECT lower(x)
                              FROM jsonb_array_elements_text(CAST(#{fileTypes} AS jsonb)) AS x
                        ))
            ) ranked
             WHERE version_rank = 1
            """)
    long countArtifacts(@Param("keyword") String keyword,
                        @Param("fileTypes") String fileTypesJson,
                        @Param("ownerUserId") Long ownerUserId);

    /**
     * 按产物独立 id 取一条<b>未删除</b>的记录。
     *
     * <p>⚠️ <b>为什么不用 {@code selectById}</b>:MyBatis Plus 的 {@code selectById} 不认
     * {@code deleted} 标记,软删过的行照样查得出来 —— 删掉的东西还能被下载,是实实在在的漏洞。
     */
    @Select("""
            SELECT * FROM t_ai_artifact
             WHERE id = #{id}
               AND deleted = false
               AND owner_user_id = #{ownerUserId}
            """)
    AiArtifactDO selectAliveById(@Param("id") long id, @Param("ownerUserId") Long ownerUserId);

    /**
     * 按来源三元组取<b>最新</b>的一条未删除记录 —— 兼容旧的寻址方式(会话 + 消息 + 序号)。
     */
    @Select("""
            SELECT * FROM t_ai_artifact
             WHERE session_id = #{sessionId}
               AND message_id = #{messageId}
               AND artifact_idx = #{artifactIdx}
               AND deleted = false
               AND owner_user_id = #{ownerUserId}
             ORDER BY create_time DESC, id DESC
             LIMIT 1
            """)
    AiArtifactDO selectAliveBySource(@Param("sessionId") String sessionId,
                                     @Param("messageId") String messageId,
                                     @Param("artifactIdx") int artifactIdx,
                                     @Param("ownerUserId") Long ownerUserId);

    /**
     * 按来源三元组列出<b>未删除</b>的记录 —— 删除时用(要拿到文件名回给前端)。
     *
     * <p>⚠️ <b>用列表而不是取一条</b>:同一份源文件的多次产出是<b>多行</b>,按三元组删一次要全删掉;
     * 回给前端的文件名取<b>最新</b>那一行的(所以这里 ORDER BY DESC)。
     */
    @Select("""
            SELECT * FROM t_ai_artifact
             WHERE session_id = #{sessionId}
               AND message_id = #{messageId}
               AND artifact_idx = #{artifactIdx}
               AND deleted = false
               AND owner_user_id = #{ownerUserId}
             ORDER BY create_time DESC, id DESC
            """)
    List<AiArtifactDO> listBySource(@Param("sessionId") String sessionId,
                                    @Param("messageId") String messageId,
                                    @Param("artifactIdx") int artifactIdx,
                                    @Param("ownerUserId") Long ownerUserId);

    /**
     * 按存储路径取<b>最新</b>的一条未删除记录。
     */
    @Select("""
            SELECT * FROM t_ai_artifact
             WHERE source_path = #{sourcePath}
               AND deleted = false
               AND owner_user_id = #{ownerUserId}
             ORDER BY create_time DESC, id DESC
             LIMIT 1
            """)
    AiArtifactDO selectAliveBySourcePath(@Param("sourcePath") String sourcePath,
                                         @Param("ownerUserId") Long ownerUserId);

    /**
     * 墓碑删除(按独立 id)—— <b>删的是这个 id 所属「同源」分组的全部版本</b>。
     *
     * <p>⚠️ <b>为什么是墓碑而不是物理删</b>:WeKnora 也是这么做的(行保留、{@code deleted_at} 置位,
     * 字节由 GC 回收、路径故意保留以便 GC 重试)。物理删了行就再也查不出「这个文件曾经存在过」,
     * 也就没法统计、没法追责。
     *
     * <p>⚠️ <b>按 id 删也要删整组</b>:契约 B-2 写的是「删的是这份源文件的全部版本」,
     * 而一份源文件现在是多行。只删一行的话,用户删完还能在列表里看到旧版本。
     *
     * @return 影响行数(0 = 本来就不存在 / 已经删过 / 不属于你)
     */
    @Update("""
            UPDATE t_ai_artifact a SET
                deleted = true,
                deleted_time = now(),
                update_time = now()
             WHERE a.deleted = false
               AND a.owner_user_id = #{ownerUserId}
               AND (CASE
                      WHEN a.session_id IS NOT NULL AND a.message_id IS NOT NULL AND a.artifact_idx IS NOT NULL
                        THEN a.session_id || '|' || a.message_id || '|' || a.artifact_idx::text
                      ELSE COALESCE(a.source_path, a.id::text)
                    END) = (
                   SELECT CASE
                            WHEN a.session_id IS NOT NULL AND a.message_id IS NOT NULL AND a.artifact_idx IS NOT NULL
                              THEN a.session_id || '|' || a.message_id || '|' || a.artifact_idx::text
                            ELSE COALESCE(a.source_path, a.id::text)
                          END
                     FROM t_ai_artifact a
                    WHERE a.id = #{id} AND a.deleted = false)
            """)
    int softDeleteById(@Param("id") long id, @Param("ownerUserId") Long ownerUserId);

    /**
     * 墓碑删除(按来源三元组)—— 兼容旧的寻址方式,删掉该三元组的全部版本。
     *
     * @return 影响行数
     */
    @Update("""
            UPDATE t_ai_artifact SET
                deleted = true,
                deleted_time = now(),
                update_time = now()
             WHERE session_id = #{sessionId}
               AND message_id = #{messageId}
               AND artifact_idx = #{artifactIdx}
               AND deleted = false
               AND owner_user_id = #{ownerUserId}
            """)
    int softDeleteBySource(@Param("sessionId") String sessionId,
                           @Param("messageId") String messageId,
                           @Param("artifactIdx") int artifactIdx,
                           @Param("ownerUserId") Long ownerUserId);
}
