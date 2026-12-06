package com.smartqa.chat.domain.dos;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 自动化运行记录 DO —— 对应表 {@code t_ai_automation_run}。
 *
 * <p>每一次执行落一行:什么时候排的期、怎么触发的、跑了多久、结果是什么、错在哪。
 *
 * <p>⚠️ <b>id 是 uuid 字符串</b>(理由同 {@link AiAutomationDO})。
 *
 * <p>⚠️ <b>{@code session_id} / {@code user_message_id} / {@code assistant_message_id}
 * 是「每次运行开一个会话」的执行上下文</b>(lead 拍板,照搬 WeKnora 的 {@code runSession}):
 * 自动化产出的消息天然挂在 {@code t_chat} 上,和产物库(独立 artifact id + 可空来源三元组)对齐。
 *
 * <p>⚠️ 状态 8 值:{@code queued} / {@code running} / {@code awaiting_approval} /
 * {@code succeeded} / {@code failed} / {@code cancelled} / {@code skipped} / {@code needs_attention}。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("t_ai_automation_run")
public class AiAutomationRunDO {

    /**
     * 主键(UUID 字符串,应用侧生成)
     */
    @TableId(type = IdType.INPUT)
    private String id;

    /**
     * 属于哪个自动化(不建外键,但值是 uuid)
     */
    private String automationId;

    /**
     * 排期时间(排期触发 = 那个槽位的时间;手动触发 = 发起时刻)
     */
    private Instant scheduledAt;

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
     * 待审批的 prompt ID(access_level=confirm 时有值)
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
     * 真正开始跑的时间
     */
    private Instant startedAt;

    /**
     * 结束时间
     */
    private Instant finishedAt;

    /**
     * 软删标记
     */
    private Boolean deleted;

    /**
     * 创建时间(数据库默认值 CURRENT_TIMESTAMP)
     */
    private Instant createTime;

    /**
     * 更新时间(数据库默认值 CURRENT_TIMESTAMP)
     */
    private Instant updateTime;
}
