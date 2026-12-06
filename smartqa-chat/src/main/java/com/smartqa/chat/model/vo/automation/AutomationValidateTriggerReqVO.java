package com.smartqa.chat.model.vo.automation;

import lombok.Data;

/**
 * 校验触发条件入参 —— C-9。
 *
 * <p>用户在新建表单里敲完 cron 就能点「试一下」,后端回未来 3 次触发时间。
 */
@Data
public class AutomationValidateTriggerReqVO {

    /**
     * 要校验的触发条件(非法 → 20054)
     */
    private AutomationTriggerVO trigger;
}
