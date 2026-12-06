package com.smartqa.chat.model.vo.automation;

import com.smartqa.chat.domain.dos.AiAutomationRunDO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 自动化运行记录 —— 运行历史里的一行(契约 §6.2)。
 *
 * <p>⚠️ <b>{@link #status} 是 8 值枚举</b>:
 * {@code queued} / {@code running} / {@code awaiting_approval} / {@code succeeded} /
 * {@code failed} / {@code cancelled} / {@code skipped} / {@code needs_attention}。
 *
 * <p>⚠️ {@link #sessionId} / {@link #userMessageId} / {@link #assistantMessageId}
 * 是「每次运行开一个会话」的执行上下文 —— 自动化产出的消息挂在 {@code t_chat} 上。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AutomationRunVO {

    /**
     * 运行记录 ID(UUID 字符串)
     */
    private String id;

    /**
     * 属于哪个自动化
     */
    private String automationId;

    /**
     * 排期时间(ISO-8601)
     */
    private String scheduledAt;

    /**
     * 触发方式:schedule / manual / misfire
     */
    private String triggerKind;

    /**
     * 运行状态(8 值枚举)
     */
    private String status;

    /**
     * 本次运行开出来的会话 ID
     */
    private String sessionId;

    /**
     * 本次运行的用户消息 ID
     */
    private String userMessageId;

    /**
     * 本次运行的助手消息 ID
     */
    private String assistantMessageId;

    /**
     * 待审批的 prompt ID
     */
    private String pendingPromptId;

    /**
     * 是否收到过取消请求
     */
    private Boolean cancelRequested;

    /**
     * 运行产出的正文
     */
    private String answer;

    /**
     * 失败原因
     */
    private String error;

    /**
     * 开始时间(ISO-8601)
     */
    private String startedAt;

    /**
     * 结束时间(ISO-8601)
     */
    private String finishedAt;

    /**
     * 创建时间(ISO-8601)
     */
    private String createTime;

    /**
     * 从 DO 转成 VO。
     *
     * @param row 运行记录
     * @return VO;row 为 null 时返回 null
     */
    public static AutomationRunVO from(AiAutomationRunDO row) {
        if (row == null) {
            return null;
        }
        return AutomationRunVO.builder()
                .id(row.getId())
                .automationId(row.getAutomationId())
                .scheduledAt(iso(row.getScheduledAt()))
                .triggerKind(row.getTriggerKind())
                .status(row.getStatus())
                .sessionId(row.getSessionId())
                .userMessageId(row.getUserMessageId())
                .assistantMessageId(row.getAssistantMessageId())
                .pendingPromptId(row.getPendingPromptId())
                .cancelRequested(row.getCancelRequested())
                .answer(row.getAnswer())
                .error(row.getError())
                .startedAt(iso(row.getStartedAt()))
                .finishedAt(iso(row.getFinishedAt()))
                .createTime(iso(row.getCreateTime()))
                .build();
    }

    /**
     * 批量转换(运行历史列表用)。
     *
     * @param rows 运行记录列表
     * @return VO 列表
     */
    public static List<AutomationRunVO> from(List<AiAutomationRunDO> rows) {
        if (rows == null) {
            return List.of();
        }
        return rows.stream().map(AutomationRunVO::from).toList();
    }

    private static String iso(java.time.Instant value) {
        return value == null ? null : value.toString();
    }
}
