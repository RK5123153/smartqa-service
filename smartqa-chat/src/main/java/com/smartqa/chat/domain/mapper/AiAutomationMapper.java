package com.smartqa.chat.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smartqa.chat.domain.dos.AiAutomationDO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.Instant;
import java.util.List;

/**
 * 自动化任务 Mapper —— 对应表 {@code t_ai_automation}。
 *
 * <p>⚠️ <b>为什么插入 / 更新不用 {@code BaseMapper} 的默认实现</b>:
 * {@code trigger} / {@code limits} 是 <b>jsonb</b> 列,pgjdbc 不肯把 varchar 隐式转成 jsonb
 * (报 "column trigger is of type jsonb but expression is of type character varying"),
 * 所以写操作必须显式 {@code CAST(#{x} AS jsonb)}。
 *
 * <p>⚠️ <b>没有 XML mapper</b>(全仓没有 {@code resources/mapper/*.xml}),SQL 全写在 Java 文本块里。
 *
 * <p>⚠️ <b>PG 的可空参数必须 CAST</b>:MyBatis 给 null 参数发的是「类型未定」,
 * PG 靠 CAST 推类型 —— 不 CAST 直接报 {@code could not determine data type of parameter}。
 */
public interface AiAutomationMapper extends BaseMapper<AiAutomationDO> {

    /**
     * 插入一行自动化任务。
     *
     * <p>⚠️ <b>不要写 RETURNING id</b>:MyBatis 的 {@code @Insert} 对 {@code RETURNING} 的映射不可靠
     * (实测拿回来是 -1,那是影响行数)。id 由应用侧生成(UUID),不用回查。
     *
     * @param row 要落库的行
     * @return 影响行数
     */
    @Insert("""
            INSERT INTO t_ai_automation (
                id, code, name, description, enabled, model_id, instruction, trigger,
                session_mode, persistent_session_id, carry_last_result, misfire_policy,
                overlap_policy, access_level, approval_timeout_minutes, limits, notify_on_success,
                next_run_at, last_run_at, last_success_at, last_run_status, active_run_status,
                consecutive_failures, paused_reason, owner_user_id, deleted,
                create_time, update_time)
            VALUES (
                CAST(#{id} AS uuid), #{code}, #{name}, #{description}, #{enabled},
                #{modelId}, #{instruction}, CAST(#{trigger} AS jsonb),
                #{sessionMode}, #{persistentSessionId}, #{carryLastResult}, #{misfirePolicy},
                #{overlapPolicy}, #{accessLevel}, #{approvalTimeoutMinutes},
                CAST(#{limits} AS jsonb), #{notifyOnSuccess},
                #{nextRunAt}, #{lastRunAt}, #{lastSuccessAt}, #{lastRunStatus}, #{activeRunStatus},
                #{consecutiveFailures}, #{pausedReason}, #{ownerUserId}, #{deleted},
                CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
            """)
    int insertRow(AiAutomationDO row);

    /**
     * <b>局部更新</b> —— 语义是「没带的字段保持原值」(WeKnora 的 {@code AutomationPatch} 语义)。
     *
     * <p>⚠️ <b>用 COALESCE 而不是 MyBatis-Plus 的 updateById</b>:
     * updateById 只更新非 null 字段(等价于 COALESCE),但它<b>没法把字段置空</b>;
     * 而这里 jsonb 列必须 CAST 才能写,updateById 生成不了这个 CAST。
     *
     * @param row 只把要改的字段填上,其余留 null
     * @return 影响行数
     */
    @Update("""
            UPDATE t_ai_automation SET
                name = COALESCE(CAST(#{name} AS text), name),
                description = COALESCE(CAST(#{description} AS text), description),
                model_id = COALESCE(CAST(#{modelId} AS text), model_id),
                instruction = COALESCE(CAST(#{instruction} AS text), instruction),
                trigger = COALESCE(CAST(#{trigger} AS jsonb), trigger),
                session_mode = COALESCE(CAST(#{sessionMode} AS text), session_mode),
                persistent_session_id = COALESCE(CAST(#{persistentSessionId} AS text), persistent_session_id),
                carry_last_result = COALESCE(CAST(#{carryLastResult} AS boolean), carry_last_result),
                misfire_policy = COALESCE(CAST(#{misfirePolicy} AS text), misfire_policy),
                overlap_policy = COALESCE(CAST(#{overlapPolicy} AS text), overlap_policy),
                access_level = COALESCE(CAST(#{accessLevel} AS text), access_level),
                approval_timeout_minutes = COALESCE(CAST(#{approvalTimeoutMinutes} AS integer), approval_timeout_minutes),
                limits = COALESCE(CAST(#{limits} AS jsonb), limits),
                notify_on_success = COALESCE(CAST(#{notifyOnSuccess} AS boolean), notify_on_success),
                update_time = CURRENT_TIMESTAMP
            WHERE id = CAST(#{id} AS uuid) AND deleted = false
            """)
    int updatePartial(AiAutomationDO row);

    /**
     * 写回「下次触发时间」—— 改触发条件 / 恢复任务时重算。
     *
     * <p>⚠️ 这个方法<b>能置空</b>({@code next_run_at = NULL}):一次性任务跑完就没有下次了。
     *
     * @param id        自动化 ID
     * @param nextRunAt 下次触发时间(null = 没有下次)
     * @return 影响行数
     */
    @Update("""
            UPDATE t_ai_automation SET
                next_run_at = #{nextRunAt},
                update_time = CURRENT_TIMESTAMP
            WHERE id = CAST(#{id} AS uuid) AND deleted = false
            """)
    int updateSchedule(@Param("id") String id, @Param("nextRunAt") Instant nextRunAt);

    /**
     * 写回运行态字段 —— 这里是<b>显式赋值</b>(null 也有意义:
     * {@code active_run_status = NULL} 表示「当前没有活跃运行」)。
     *
     * @param row 只填运行态字段的那几列
     * @return 影响行数
     */
    @Update("""
            UPDATE t_ai_automation SET
                enabled = COALESCE(CAST(#{enabled} AS boolean), enabled),
                last_run_at = #{lastRunAt},
                last_success_at = #{lastSuccessAt},
                last_run_status = COALESCE(CAST(#{lastRunStatus} AS text), last_run_status),
                active_run_status = CAST(#{activeRunStatus} AS text),
                consecutive_failures = COALESCE(CAST(#{consecutiveFailures} AS integer), consecutive_failures),
                paused_reason = CAST(#{pausedReason} AS text),
                update_time = CURRENT_TIMESTAMP
            WHERE id = CAST(#{id} AS uuid) AND deleted = false
            """)
    int updateRunState(AiAutomationDO row);

    /**
     * 启停切换 —— 暂停时写原因,恢复时清原因。
     *
     * @param id           自动化 ID
     * @param enabled      true = 启用 / false = 暂停
     * @param pausedReason 暂停原因(null = 清空)
     * @return 影响行数
     */
    @Update("""
            UPDATE t_ai_automation SET
                enabled = #{enabled},
                paused_reason = CAST(#{pausedReason} AS text),
                update_time = CURRENT_TIMESTAMP
            WHERE id = CAST(#{id} AS uuid) AND deleted = false
            """)
    int setEnabled(@Param("id") String id, @Param("enabled") boolean enabled,
                   @Param("pausedReason") String pausedReason);

    /**
     * 软删 —— 只改标记,不改名,好让「同名的活任务不许并存」这条规则不被软删的行干扰。
     *
     * @param id 自动化 ID
     * @return 影响行数
     */
    @Update("""
            UPDATE t_ai_automation SET
                deleted = true,
                deleted_time = CURRENT_TIMESTAMP,
                update_time = CURRENT_TIMESTAMP
            WHERE id = CAST(#{id} AS uuid) AND deleted = false
            """)
    int softDelete(@Param("id") String id);

    /**
     * 同名的活任务有几条 —— 「已经有同名的自动化任务了」(20052)。
     *
     * @param name      任务名
     * @param excludeId 要排除的 ID(更新时排除自己;新建时传 null)
     * @return 命中的条数
     */
    @Select("""
            SELECT COUNT(*)
              FROM t_ai_automation
             WHERE deleted = false
               AND name = CAST(#{name} AS text)
               AND (CAST(#{excludeId} AS uuid) IS NULL OR id <> CAST(#{excludeId} AS uuid))
            """)
    long countByName(@Param("name") String name, @Param("excludeId") String excludeId);

    /**
     * 列表页 —— 一页数据。
     *
     * <p>⚠️ <b>过滤条件必须和 {@link #countList} 完全一致</b>:少一个就会出现
     * 「共 30 条」但翻到底只有 8 条。
     *
     * <p>⚠️ <b>必须带 {@code ownerUserId}</b>:不带就是「任何人可枚举全部自动化任务」。
     *
     * @param enabled     按启用状态过滤(null = 不过滤)
     * @param keyword     关键词(按任务名 / 指令内容模糊匹配;null = 不过滤)
     * @param ownerUserId 当前登录用户;只返回归属他的自动化
     * @param limit       本页条数
     * @param offset      偏移量(long —— 页码无上限,(current-1)*size 在 int 里会溢出)
     * @return 本页数据
     */
    @Select("""
            SELECT * FROM t_ai_automation
             WHERE deleted = false
               AND owner_user_id = #{ownerUserId}
               AND (CAST(#{enabled} AS boolean) IS NULL OR enabled = CAST(#{enabled} AS boolean))
               AND (CAST(#{keyword} AS text) IS NULL
                    OR strpos(lower(name), lower(CAST(#{keyword} AS text))) > 0
                    OR strpos(lower(COALESCE(instruction, '')), lower(CAST(#{keyword} AS text))) > 0)
             ORDER BY create_time DESC, id DESC
             LIMIT #{limit} OFFSET #{offset}
            """)
    List<AiAutomationDO> listPage(@Param("enabled") Boolean enabled, @Param("keyword") String keyword,
                                  @Param("ownerUserId") Long ownerUserId,
                                  @Param("limit") int limit, @Param("offset") long offset);

    /**
     * 列表页总数 —— 过滤条件必须和 {@link #listPage} 一致。
     *
     * @param enabled     按启用状态过滤(null = 不过滤)
     * @param keyword     关键词(null = 不过滤)
     * @param ownerUserId 当前登录用户
     * @return 总条数
     */
    @Select("""
            SELECT COUNT(*)
              FROM t_ai_automation
             WHERE deleted = false
               AND owner_user_id = #{ownerUserId}
               AND (CAST(#{enabled} AS boolean) IS NULL OR enabled = CAST(#{enabled} AS boolean))
               AND (CAST(#{keyword} AS text) IS NULL
                    OR strpos(lower(name), lower(CAST(#{keyword} AS text))) > 0
                    OR strpos(lower(COALESCE(instruction, '')), lower(CAST(#{keyword} AS text))) > 0)
            """)
    long countList(@Param("enabled") Boolean enabled, @Param("keyword") String keyword,
                   @Param("ownerUserId") Long ownerUserId);

    /**
     * 到点的任务 —— 调度器轮询用。
     *
     * <p>⚠️ <b>按 next_run_at 排期,而不是给每个任务注册一个定时器</b>:
     * 注册式调度器在进程重启后要把所有任务重新注册一遍(注册漏了 = 那个任务再也不会跑),
     * 而「到期时间」存在库里,重启后天然自愈。
     *
     * @param now   当前时间
     * @param limit 一轮最多处理多少条
     * @return 到期的任务(按到期时间从早到晚)
     */
    @Select("""
            SELECT * FROM t_ai_automation
             WHERE deleted = false
               AND enabled = true
               AND next_run_at IS NOT NULL
               AND next_run_at <= #{now}
             ORDER BY next_run_at ASC
             LIMIT #{limit}
            """)
    List<AiAutomationDO> selectDue(@Param("now") Instant now, @Param("limit") int limit);

    /**
     * 按 ID 取一条(不算软删的行)—— 详情 / 更新前先看一眼。
     *
     * @param id 自动化 ID
     * @return 自动化;不存在时 null
     */
    @Select("""
            SELECT * FROM t_ai_automation
             WHERE id = CAST(#{id} AS uuid) AND deleted = false
            """)
    AiAutomationDO selectAlive(@Param("id") String id);
}
