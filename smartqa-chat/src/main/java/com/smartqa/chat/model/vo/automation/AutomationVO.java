package com.smartqa.chat.model.vo.automation;

import com.smartqa.chat.domain.dos.AiAutomationDO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 自动化任务 —— 列表项 / 详情共用一份(契约 §6.1)。
 *
 * <p>⚠️ <b>{@link #id} 是字符串(UUID)不是数字</b>:WeKnora 就是 UUID 字符串,
 * 前端 {@code AutomationVO.id} 也按 string 实现。
 *
 * <p>⚠️ <b>时间字段一律 String(ISO-8601,UTC)</b>:前端拿到的就是能直接
 * {@code new Date(x)} 的字符串,不用猜时区。
 *
 * <p>⚠️ <b>状态枚举 8 个值</b>({@link #lastRunStatus} / {@link #activeRunStatus}):
 * {@code queued} / {@code running} / {@code awaiting_approval} / {@code succeeded} /
 * {@code failed} / {@code cancelled} / {@code skipped} / {@code needs_attention};
 * {@code lastRunStatus} 为空串 = 从未跑过。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AutomationVO {

    /**
     * 任务 ID(UUID 字符串)
     */
    private String id;

    /**
     * 任务名
     */
    private String name;

    /**
     * 备注
     */
    private String description;

    /**
     * 是否启用(false = 已暂停)—— 前端「启用中 / 已暂停」两个 tab 的依据
     */
    private Boolean enabled;

    /**
     * 用哪个模型 —— 不透明字符串
     */
    private String modelId;

    /**
     * 指令正文(搜索字段之一)
     */
    private String instruction;

    /**
     * 触发条件
     */
    private AutomationTriggerVO trigger;

    /**
     * 会话模式:per_run / persistent
     */
    private String sessionMode;

    /**
     * persistent 模式下的固定会话 ID
     */
    private String persistentSessionId;

    /**
     * 是否把上一次的产出带进这一次
     */
    private Boolean carryLastResult;

    /**
     * 错过策略:skip / run_once
     */
    private String misfirePolicy;

    /**
     * 重叠策略:skip / queue
     */
    private String overlapPolicy;

    /**
     * 权限档位:read_only / confirm / auto_write
     */
    private String accessLevel;

    /**
     * 审批超时(分钟)
     */
    private Integer approvalTimeoutMinutes;

    /**
     * 运行限制
     */
    private AutomationLimitsVO limits;

    /**
     * 成功时是否发站内通知
     */
    private Boolean notifyOnSuccess;

    /**
     * 下次触发时间(ISO-8601;null = 没有下次)—— 卡片底「下次运行」
     */
    private String nextRunAt;

    /**
     * 上次运行时间(ISO-8601)
     */
    private String lastRunAt;

    /**
     * 上次成功时间(ISO-8601)
     */
    private String lastSuccessAt;

    /**
     * 上次运行状态(8 值枚举;空串 = 从未跑过)
     */
    private String lastRunStatus;

    /**
     * 当前活跃运行的状态(queued / running / awaiting_approval)
     */
    private String activeRunStatus;

    /**
     * 连续失败次数
     */
    private Integer consecutiveFailures;

    /**
     * 暂停原因文案(卡片上显示)
     */
    private String pausedReason;

    /**
     * 创建时间(ISO-8601)
     */
    private String createTime;

    /**
     * 更新时间(ISO-8601)
     */
    private String updateTime;

    /**
     * 从 DO 转成 VO。
     *
     * @param row 自动化任务
     * @return VO;row 为 null 时返回 null
     */
    public static AutomationVO from(AiAutomationDO row) {
        if (row == null) {
            return null;
        }
        return AutomationVO.builder()
                .id(row.getId())
                .name(row.getName())
                .description(row.getDescription())
                .enabled(row.getEnabled())
                .modelId(row.getModelId())
                .instruction(row.getInstruction())
                .trigger(AutomationTriggerVO.fromJson(row.getTrigger()))
                .sessionMode(row.getSessionMode())
                .persistentSessionId(row.getPersistentSessionId())
                .carryLastResult(row.getCarryLastResult())
                .misfirePolicy(row.getMisfirePolicy())
                .overlapPolicy(row.getOverlapPolicy())
                .accessLevel(row.getAccessLevel())
                .approvalTimeoutMinutes(row.getApprovalTimeoutMinutes())
                .limits(AutomationLimitsVO.fromJson(row.getLimits()))
                .notifyOnSuccess(row.getNotifyOnSuccess())
                .nextRunAt(iso(row.getNextRunAt()))
                .lastRunAt(iso(row.getLastRunAt()))
                .lastSuccessAt(iso(row.getLastSuccessAt()))
                .lastRunStatus(row.getLastRunStatus())
                .activeRunStatus(row.getActiveRunStatus())
                .consecutiveFailures(row.getConsecutiveFailures())
                .pausedReason(row.getPausedReason())
                .createTime(iso(row.getCreateTime()))
                .updateTime(iso(row.getUpdateTime()))
                .build();
    }

    /**
     * 批量转换(列表页用)。
     *
     * @param rows 自动化任务列表
     * @return VO 列表
     */
    public static List<AutomationVO> from(List<AiAutomationDO> rows) {
        if (rows == null) {
            return List.of();
        }
        return rows.stream().map(AutomationVO::from).toList();
    }

    /**
     * 时间 → ISO-8601 字符串(UTC)。
     *
     * <p>⚠️ 用 {@link Instant#toString()} 而不是本地时区格式化:
     * 前端拿到的必须是<b>同一个绝对时刻</b>的两种写法,不能因为服务端时区变了就漂 8 小时。
     *
     * @param value 时间点(可空)
     * @return ISO-8601 文本;入参为 null 时返回 null
     */
    private static String iso(java.time.Instant value) {
        return value == null ? null : value.toString();
    }
}
