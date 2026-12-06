package com.smartqa.chat.model.vo.automation;

import lombok.Data;

/**
 * 新建自动化入参 —— C-3。
 *
 * <p>⚠️ <b>这里不写 {@code @NotBlank}</b>:「名称为空」有专门的业务错误码
 * {@code 20051 AUTOMATION_NAME_EMPTY}、「指令为空」是 {@code 20053} ——
 * 用 Bean Validation 拦的话抛出去的是通用校验错误,前端拿不到业务码。
 * 所以校验放在 service 层(见 {@code AutomationServiceImpl#create})。
 */
@Data
public class AutomationCreateReqVO {

    /**
     * 任务名(必填,空 → 20051)
     */
    private String name;

    /**
     * 备注
     */
    private String description;

    /**
     * 用哪个模型 —— 不透明字符串(跨服务,不建外键、不跨服务校验)
     */
    private String modelId;

    /**
     * 指令正文(必填,空 → 20053)
     */
    private String instruction;

    /**
     * 触发条件(必填;cron 表达式非法 → 20054)
     */
    private AutomationTriggerVO trigger;

    /**
     * 会话模式:per_run(默认,每次运行开一个会话) / persistent
     */
    private String sessionMode;

    /**
     * 是否把上一次的产出带进这一次
     */
    private Boolean carryLastResult;

    /**
     * 错过策略:skip(默认) / run_once
     */
    private String misfirePolicy;

    /**
     * 重叠策略:skip(默认) / queue
     */
    private String overlapPolicy;

    /**
     * 权限档位:read_only(默认) / confirm / auto_write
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
