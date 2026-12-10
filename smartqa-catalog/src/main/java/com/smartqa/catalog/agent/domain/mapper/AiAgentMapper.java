package com.smartqa.catalog.agent.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smartqa.catalog.agent.domain.dos.AiAgentDO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 智能体 Mapper —— 对应表 {@code t_ai_agent}(库 pg_catalog)。
 *
 * <p>⚠️ <b>没有 XML mapper</b>(全仓都没有):SQL 写在 Java 文本块 {@code """} 里。
 *
 * <p>⚠️ <b>列表和计数的过滤条件必须完全一致</b> —— 少一个就会出现
 * 「共 30 条」但翻到底只有 8 条。所以过滤条件抽成一个常量,两处 SQL 拼同一个。
 *
 * <p>⚠️ <b>用户 ID 是字符串</b>:列是 {@code varchar(64)}(与 {@code t_user.id} 同型),
 * 所以比对一律写成 {@code 列::text = CAST(? AS text)} —— 这样列还是 bigint 的老库也能跑
 * (迁移见 {@code deploy/db/10_catalog_agent.sql} 末尾),迁完之后 {@code ::text} 变成空操作。
 */
public interface AiAgentMapper extends BaseMapper<AiAgentDO> {

    /**
     * 列表 / 计数的<b>公共过滤条件</b>。
     *
     * <p>⚠️ Java 里的 {@code static final String} 常量可以参与注解里的字符串拼接(编译期常量折叠),
     * 所以「列表 SQL」和「count SQL」天生用的是同一段条件 —— 不会出现「改了列表忘了改计数」这种坑。
     *
     * <p>⚠️ <b>可见性</b>:只返回「我自己建的」+「内置的」。{@code creator_user_id IS NULL}
     * 的历史无主行(既不是我建的、也不是内置的)对谁都不可见 —— catalog 里没有 admin 概念,
     * 「只有 admin 可见」这条得等有角色体系了再补。
     *
     * <p>可空参数一律 {@code CAST(... AS ...)}:MyBatis 给 null 参数发的是「类型未定」,
     * PG 靠 CAST 推类型,不 CAST 直接报 {@code could not determine data type of parameter}。
     */
    String FILTER = """
            a.deleted = false
              AND (a.creator_user_id::text = CAST(#{userId} AS text)
                   OR a.is_builtin = true)
              AND (CAST(#{keyword} AS text) IS NULL
                   OR strpos(lower(a.name), lower(CAST(#{keyword} AS text))) > 0
                   OR strpos(lower(coalesce(a.description, '')), lower(CAST(#{keyword} AS text))) > 0
                   OR strpos(lower(a.code), lower(CAST(#{keyword} AS text))) > 0)
              AND (CAST(#{creator} AS text) IS NULL
                   OR CAST(#{creator} AS text) = 'all'
                   OR (CAST(#{creator} AS text) = 'mine'
                       AND a.creator_user_id::text = CAST(#{userId} AS text))
                   OR (CAST(#{creator} AS text) = 'others'
                       AND (a.creator_user_id IS NULL
                            OR a.creator_user_id::text <> CAST(#{userId} AS text))))
              AND (CAST(#{scope} AS text) IS NULL
                   OR CAST(#{scope} AS text) = 'all'
                   OR (CAST(#{scope} AS text) = 'mine'
                       AND a.creator_user_id::text = CAST(#{userId} AS text))
                   OR (CAST(#{scope} AS text) = 'favorites'
                       AND EXISTS (SELECT 1
                                     FROM t_user_favorite f
                                    WHERE f.user_id::text = CAST(#{userId} AS text)
                                      AND f.resource_type = 'agent'
                                      AND f.deleted = false
                                      AND f.resource_id = a.id::text)))
            """;

    /**
     * 分页列表 —— 过滤条件见 {@link #FILTER}。
     *
     * <p>排序:
     * <ul>
     *   <li>{@code scope=recents}:最近使用时间倒序(没有使用过时间的排最后);</li>
     *   <li>其它:排序号 → id(稳定,不会每次翻页顺序都变)。</li>
     * </ul>
     *
     * <p>⚠️ {@code LIMIT #{limit} OFFSET #{offset}} 是手写的 —— 本项目<b>没装</b>
     * MyBatis-Plus 的分页插件。
     */
    @Select("SELECT a.* FROM t_ai_agent a WHERE " + FILTER + """
            ORDER BY CASE WHEN CAST(#{scope} AS text) = 'recents' THEN a.last_used_at END DESC NULLS LAST,
                     CASE WHEN CAST(#{scope} AS text) = 'recents' THEN a.update_time END DESC,
                     a.sort_no,
                     a.id
            LIMIT #{limit} OFFSET #{offset}
            """)
    List<AiAgentDO> pageAgents(@Param("keyword") String keyword,
                               @Param("creator") String creator,
                               @Param("scope") String scope,
                               @Param("userId") String userId,
                               @Param("limit") int limit,
                               @Param("offset") long offset);

    /**
     * 总条数 —— <b>过滤条件必须和 {@link #pageAgents} 完全一致</b>。
     */
    @Select("SELECT COUNT(1) FROM t_ai_agent a WHERE " + FILTER)
    long countAgents(@Param("keyword") String keyword,
                     @Param("creator") String creator,
                     @Param("scope") String scope,
                     @Param("userId") String userId);

    /**
     * 按主键查一行(只查没被软删的)。
     */
    @Select("SELECT * FROM t_ai_agent WHERE id = #{id} AND deleted = false")
    AiAgentDO selectActiveById(@Param("id") Long id);

    /**
     * 按 {@code code} 查主键 —— 插入后拿自增 ID 用(不用 {@code RETURNING id})。
     */
    @Select("SELECT id FROM t_ai_agent WHERE code = #{code}")
    Long selectIdByCode(@Param("code") String code);

    /**
     * 同名检查(大小写不敏感)—— {@code excludeId} 用于「改名时排除自己」。
     *
     * <p>⚠️ 软删掉的同名行不算 —— 删掉的名字应该能再用。
     */
    @Select("""
            SELECT COUNT(1) FROM t_ai_agent
             WHERE deleted = false
               AND lower(name) = lower(CAST(#{name} AS text))
               AND (CAST(#{excludeId} AS bigint) IS NULL OR id <> CAST(#{excludeId} AS bigint))
            """)
    long countByName(@Param("name") String name, @Param("excludeId") Long excludeId);

    /**
     * 「对本人停用」开关 —— A-7 的 toggle 改的是 {@code disabled_by_me},<b>不是</b> {@code enabled}。
     *
     * <p>依据 WeKnora {@code api/agent/index.ts:190-193} 的 {@code disabled_by_me}:
     * 用户「停用」一个智能体,影响的是<b>他自己</b>的列表,不是把智能体从全局下架。
     */
    @Update("""
            UPDATE t_ai_agent
               SET disabled_by_me = #{disabled}, update_time = CURRENT_TIMESTAMP
             WHERE id = #{id} AND deleted = false
            """)
    int updateDisabledByMe(@Param("id") Long id, @Param("disabled") boolean disabled);

    /**
     * 软删 —— ⚠️ 手写 {@code deleted = false} 条件,不用 {@code @TableLogic}。
     */
    @Update("""
            UPDATE t_ai_agent
               SET deleted = true, deleted_time = CURRENT_TIMESTAMP, update_time = CURRENT_TIMESTAMP
             WHERE id = #{id} AND deleted = false
            """)
    int softDelete(@Param("id") Long id);

    /**
     * 插入一行。
     *
     * <p>⚠️ <b>没有 {@code RETURNING id}</b>:MyBatis 的 {@code @Insert} 对 RETURNING 的映射不可靠
     * (实测拿回来是 -1,那是影响行数)。ID 由调用方按 {@code code} 再查一次
     * ({@link #selectIdByCode(String)})。
     *
     * <p>⚠️ {@code config} 显式 {@code CAST(... AS jsonb)} —— 不 CAST 的话 pgjdbc 会按
     * varchar 塞进去,PG 直接拒。
     *
     * <p>⚠️ {@code creator_user_id} <b>不 CAST</b>:MyBatis 把 String 参数按「类型未定」发出去,
     * PG 会按目标列的类型推 —— 列是 {@code varchar(64)} 就原样存,列还是老的 {@code bigint}
     * 就按数字存。写成 {@code CAST(? AS text)} 反而会让 PG 报「列是 bigint 但表达式是 text」。
     */
    @Insert("""
            INSERT INTO t_ai_agent (code, name, description, avatar, agent_type, agent_mode,
                                    model_id, rerank_model_id, is_builtin, enabled, disabled_by_me,
                                    config, creator_user_id, creator_name, sort_no)
            VALUES (#{d.code}, #{d.name}, #{d.description}, #{d.avatar}, #{d.agentType}, #{d.agentMode},
                    #{d.modelId}, #{d.rerankModelId}, #{d.isBuiltin}, #{d.enabled}, #{d.disabledByMe},
                    CAST(#{d.config} AS jsonb), #{d.creatorUserId}, #{d.creatorName}, #{d.sortNo})
            """)
    int insertAgent(@Param("d") AiAgentDO row);

    /**
     * 整行写回(只写「可改」的那些列)。
     *
     * <p>⚠️ Service 层是<b>先读出旧行 → 在 Java 里合并 → 整行写回</b>:
     * 这样才能实现契约要求的「全指针语义」(没带的字段 = 保留原值,不是置空)。
     *
     * <p>⚠️ {@code is_builtin / enabled / creator_*} 不在更新列里 —— 内置标记和归属不是「编辑」能改的。
     */
    @Update("""
            UPDATE t_ai_agent
               SET name = #{d.name},
                   description = #{d.description},
                   avatar = #{d.avatar},
                   agent_type = #{d.agentType},
                   agent_mode = #{d.agentMode},
                   model_id = #{d.modelId},
                   rerank_model_id = #{d.rerankModelId},
                   config = CAST(#{d.config} AS jsonb),
                   update_time = CURRENT_TIMESTAMP
             WHERE id = #{d.id} AND deleted = false
            """)
    int updateAgent(@Param("d") AiAgentDO row);
}
