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
