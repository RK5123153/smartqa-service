package com.smartqa.chat.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smartqa.chat.domain.dos.AiAutomationRunDO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.Instant;
import java.util.List;

/**
 * 自动化运行记录 Mapper —— 对应表 {@code t_ai_automation_run}。
 *
 * <p>⚠️ <b>唯一索引 uk_ai_automation_run_slot 防重复槽位</b>:
 * 同一个 (automation_id, scheduled_at, trigger_kind) 只能落一行 ——
 * 调度器万一重扫到同一个槽位(轮询重入 / 进程重启后补扫),插不进去就直接跳过,
 * 不会把同一次排期跑两遍。
 *
 * <p>⚠️ 该索引只约束 {@code trigger_kind IN ('schedule','misfire')} —— 手动触发不受约束
 * (手动连点两次是合法操作)。
 */
public interface AiAutomationRunMapper extends BaseMapper<AiAutomationRunDO> {

    /**
     * 插入一条运行记录。
     *
     * @param row 要落库的行
     * @return 影响行数(0 = 撞上唯一索引了,说明这个槽位已经跑过)
     */
    @Insert("""
            INSERT INTO t_ai_automation_run (
                id, automation_id, scheduled_at, trigger_kind, status,
                session_id, user_message_id, assistant_message_id, pending_prompt_id,
                cancel_requested, answer, error, started_at, finished_at, deleted,
                create_time, update_time)
            VALUES (
                CAST(#{id} AS uuid), CAST(#{automationId} AS uuid), #{scheduledAt}, #{triggerKind}, #{status},
                #{sessionId}, #{userMessageId}, #{assistantMessageId}, #{pendingPromptId},
                #{cancelRequested}, #{answer}, #{error}, #{startedAt}, #{finishedAt}, #{deleted},
                CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
            ON CONFLICT DO NOTHING
            """)
    int insertRow(AiAutomationRunDO row);

    /**
     * 更新一条运行记录 —— <b>显式赋值</b>(null 也有意义:清空 error / pending_prompt_id)。
     *
     * @param row 要改的行(id 必填,其余按需)
     * @return 影响行数
     */
    @Update("""
            UPDATE t_ai_automation_run SET
                status = COALESCE(CAST(#{status} AS text), status),
                session_id = COALESCE(CAST(#{sessionId} AS text), session_id),
                user_message_id = COALESCE(CAST(#{userMessageId} AS text), user_message_id),
                assistant_message_id = COALESCE(CAST(#{assistantMessageId} AS text), assistant_message_id),
                pending_prompt_id = COALESCE(CAST(#{pendingPromptId} AS text), pending_prompt_id),
                cancel_requested = COALESCE(CAST(#{cancelRequested} AS boolean), cancel_requested),
                answer = COALESCE(CAST(#{answer} AS text), answer),
                error = CAST(#{error} AS text),
                started_at = COALESCE(#{startedAt}, started_at),
                finished_at = COALESCE(#{finishedAt}, finished_at),
                update_time = CURRENT_TIMESTAMP
            WHERE id = CAST(#{id} AS uuid) AND deleted = false
            """)
    int updateRow(AiAutomationRunDO row);

    /**
     * 运行历史分页 —— 一页数据。
     *
     * @param automationId 自动化 ID
     * @param limit        本页条数
     * @param offset       偏移量
     * @return 本页运行记录(新的在前)
     */
    @Select("""
            SELECT * FROM t_ai_automation_run
             WHERE deleted = false
               AND automation_id = CAST(#{automationId} AS uuid)
             ORDER BY create_time DESC, id DESC
             LIMIT #{limit} OFFSET #{offset}
            """)
    List<AiAutomationRunDO> listByAutomation(@Param("automationId") String automationId,
                                             @Param("limit") int limit, @Param("offset") long offset);

    /**
     * 运行历史总数 —— 过滤条件必须和 {@link #listByAutomation} 一致。
     *
     * @param automationId 自动化 ID
     * @return 总条数
     */
    @Select("""
            SELECT COUNT(*)
              FROM t_ai_automation_run
             WHERE deleted = false
               AND automation_id = CAST(#{automationId} AS uuid)
            """)
    long countByAutomation(@Param("automationId") String automationId);

    /**
     * 当前有没有「还在跑」的运行 —— 重叠策略(overlap_policy)要用。
     *
     * @param automationId 自动化 ID
     * @return 活跃运行(queued / running / awaiting_approval);没有时 null
     */
    @Select("""
            SELECT * FROM t_ai_automation_run
             WHERE deleted = false
               AND automation_id = CAST(#{automationId} AS uuid)
               AND status IN ('queued', 'running', 'awaiting_approval')
             ORDER BY create_time DESC, id DESC
             LIMIT 1
            """)
    AiAutomationRunDO selectActive(@Param("automationId") String automationId);

    /**
     * 待审批的运行 —— 授权放行时把它们捞出来继续跑。
     *
     * @param automationId 自动化 ID
     * @return 待审批的运行列表
     */
    @Select("""
            SELECT * FROM t_ai_automation_run
             WHERE deleted = false
               AND automation_id = CAST(#{automationId} AS uuid)
               AND status = 'awaiting_approval'
             ORDER BY create_time ASC, id ASC
            """)
    List<AiAutomationRunDO> listAwaitingApproval(@Param("automationId") String automationId);

    /**
     * 取一条运行记录(不算软删的行)。
     *
     * @param id 运行记录 ID
     * @return 运行记录;不存在时 null
     */
    @Select("""
            SELECT * FROM t_ai_automation_run
             WHERE id = CAST(#{id} AS uuid) AND deleted = false
            """)
    AiAutomationRunDO selectAlive(@Param("id") String id);

    /**
     * 认领一条排队中的运行 —— <b>原子 CAS,抢不到就别跑</b>。
     *
     * <p>⚠️ <b>为什么必须有这一步</b>:排队运行在真正开跑之前,库里的状态一直是 {@code queued}。
     * 「调度轮询兜底起跑」和「收工时起下一条」两条路都可能同时看到同一条 queued 运行并各自提交一次,
     * 靠 Java 侧的判断挡不住(两个线程读到的都是 queued)。这里用
     * {@code WHERE status = 'queued'} 让数据库裁决,只有一条 UPDATE 能命中。
     *
     * <p>⚠️ <b>顺带堵住「取消后还跑」</b>:排队中的运行被取消后状态是 {@code cancelled},
     * 已经提交到线程池的那次执行在这里认领失败、直接返回 —— 不会跑一个用户已经取消的任务。
     *
     * @param id  运行记录 ID
     * @param now 认领时刻(写进 started_at,已有值则保留)
     * @return 影响行数(1 = 认领成功;0 = 已经不是 queued,别跑)
     */
    @Update("""
            UPDATE t_ai_automation_run SET
                status = 'running',
                started_at = COALESCE(started_at, #{now}),
                update_time = CURRENT_TIMESTAMP
            WHERE id = CAST(#{id} AS uuid)
              AND status = 'queued'
              AND deleted = false
            """)
    int claimQueued(@Param("id") String id, @Param("now") Instant now);

    /**
     * 排队中(还没开始跑)的运行有几条 —— {@code overlap_policy=queue} 要「最多排一条」。
     *
     * <p>⚠️ 排在 {@code running} / {@code awaiting_approval} 前面判:那两个状态是「占着自动化」,
     * 这个是「在等位子」。queue 档只允许一条在等,再来一槽就跳过。
     *
     * @param automationId 自动化 ID
     * @return 排队中的条数
     */
    @Select("""
            SELECT COUNT(*)
              FROM t_ai_automation_run
             WHERE deleted = false
               AND automation_id = CAST(#{automationId} AS uuid)
               AND status = 'queued'
            """)
    long countQueued(@Param("automationId") String automationId);

    /**
     * 取最早那条「可以起跑」的排队运行 —— 前一次运行收工后由它接上(FIFO)。
     *
     * <p>⚠️ <b>NOT EXISTS 是必须的</b>:还有 {@code running} / {@code awaiting_approval} 占着自动化时
     * 必须返回 null,否则「前一次还没跑完就把排队的那条也拉起来」,queue 档又退化成并发。
     *
     * @param automationId 自动化 ID
     * @return 可以起跑的排队运行;没有 / 还有别的在跑时 null
     */
    @Select("""
            SELECT * FROM t_ai_automation_run q
             WHERE q.deleted = false
               AND q.automation_id = CAST(#{automationId} AS uuid)
               AND q.status = 'queued'
               AND NOT EXISTS (
                   SELECT 1 FROM t_ai_automation_run h
                    WHERE h.deleted = false
                      AND h.automation_id = q.automation_id
                      AND h.status IN ('running', 'awaiting_approval'))
             ORDER BY q.create_time ASC, q.id ASC
             LIMIT 1
            """)
    AiAutomationRunDO selectOldestQueued(@Param("automationId") String automationId);

    /**
     * 有排队运行、且当前没有任何运行占着自动化的那些自动化 ID —— 调度轮询用来兜底起跑。
     *
     * <p>⚠️ <b>为什么调度器要自己再扫一遍</b>:正常链路是「前一次收工 → 立刻起下一条」,
     * 但进程重启 / 收工那步抛异常会留下「永远排着队没人起」的运行。只靠收工回调会漏。
     *
     * @param limit 一轮最多处理多少个自动化
     * @return 可以起跑的自动化 ID 列表
     */
    @Select("""
            SELECT DISTINCT q.automation_id
              FROM t_ai_automation_run q
             WHERE q.deleted = false
               AND q.status = 'queued'
               AND NOT EXISTS (
                   SELECT 1 FROM t_ai_automation_run h
                    WHERE h.deleted = false
                      AND h.automation_id = q.automation_id
                      AND h.status IN ('running', 'awaiting_approval'))
             LIMIT #{limit}
            """)
    List<String> listStartableAutomationIds(@Param("limit") int limit);

    /**
     * 软删一条运行记录。
     *
     * @param id 运行记录 ID
     * @return 影响行数
     */
    @Update("""
            UPDATE t_ai_automation_run SET
                deleted = true,
                update_time = CURRENT_TIMESTAMP
            WHERE id = CAST(#{id} AS uuid) AND deleted = false
            """)
    int softDelete(@Param("id") String id);

    /**
     * 标记「收到取消请求」。
     *
     * @param id 运行记录 ID
     * @return 影响行数
     */
    @Update("""
            UPDATE t_ai_automation_run SET
                cancel_requested = true,
                update_time = CURRENT_TIMESTAMP
            WHERE id = CAST(#{id} AS uuid) AND deleted = false
            """)
    int requestCancel(@Param("id") String id);

    /**
     * 统计「从某时刻起、状态是 running 的运行」—— 给「上次跑到现在还没结束」兜底用。
     *
     * @param before 时刻
     * @return 条数
     */
    @Select("""
            SELECT COUNT(*)
              FROM t_ai_automation_run
             WHERE deleted = false
               AND status = 'running'
               AND started_at IS NOT NULL
               AND started_at < #{before}
            """)
    long countRunningBefore(@Param("before") Instant before);

    /**
     * 最近一次成功的运行 —— {@code carry_last_result} 要把上一次的产出带进下一次。
     *
     * @param automationId 自动化 ID
     * @return 最近一次成功的运行;没有时 null
     */
    @Select("""
            SELECT * FROM t_ai_automation_run
             WHERE deleted = false
               AND automation_id = CAST(#{automationId} AS uuid)
               AND status = 'succeeded'
               AND answer IS NOT NULL
             ORDER BY finished_at DESC NULLS LAST, id DESC
             LIMIT 1
            """)
    AiAutomationRunDO selectLastSucceeded(@Param("automationId") String automationId);
}
