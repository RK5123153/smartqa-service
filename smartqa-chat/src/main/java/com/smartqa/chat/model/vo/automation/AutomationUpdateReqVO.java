package com.smartqa.chat.model.vo.automation;

import lombok.Data;

/**
 * 编辑自动化入参 —— C-4。
 *
 * <p>⚠️ <b>语义是「没带的字段保持原值」</b>(WeKnora 的 {@code AutomationPatch}):
 * 所以这里所有字段都是<b>包装类型</b>(Boolean / Integer),不能是基本类型 ——
 * 基本类型分不清「没传」和「传了 false」。
 *
 * <p>⚠️ <b>不能用 {@code updateById} 直接刷</b>:MyBatis-Plus 的 updateById 只更新非 null 字段,
 * 看起来正好,但它<b>没法把字段置空</b>(比如把 instruction 清掉);
 * 真正实现「局部更新」的是 {@code AiAutomationMapper#updatePartial}(COALESCE 语义)。
 */
@Data
public class AutomationUpdateReqVO {

    /**
     * 要改哪条(必填,不存在 → 20050)
     */
    private String id;

    /**
     * 任务名(空 → 20051)
     */
    private String name;

    /**
     * 备注
     */
    private String description;

    /**
     * 用哪个模型
     */
    private String modelId;

    /**
     * 指令正文(空 → 20053)
     */
    private String instruction;

    /**
     * 触发条件(非法 → 20054)
     */
    private AutomationTriggerVO trigger;

    /**
     * 会话模式
     */
    private String sessionMode;

    /**
     * 是否把上一次的产出带进这一次
     */
    private Boolean carryLastResult;

    /**
     * 错过策略
     */
    private String misfirePolicy;

    /**
     * 重叠策略
     */
    private String overlapPolicy;

    /**
     * 权限档位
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
}
