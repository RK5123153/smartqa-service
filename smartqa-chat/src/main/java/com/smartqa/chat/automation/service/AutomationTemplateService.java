package com.smartqa.chat.automation.service;

import com.smartqa.chat.domain.dos.AiAutomationDO;
import com.smartqa.chat.domain.dos.AiAutomationRunDO;
import org.springframework.stereotype.Service;

import java.time.Instant;

/**
 * 指令模板渲染 —— 把 {@code instruction} 里的占位符换成真值。
 *
 * <p>支持的占位符(和 WeKnora 一致):
 * <ul>
 *   <li>{@code {{now}}} —— 本次运行时刻</li>
 *   <li>{@code {{last_run_at}}} —— 上次运行时刻(没跑过 = 空串)</li>
 *   <li>{@code {{last_success_at}}} —— 上次成功时刻(没成功过 = 空串)</li>
 *   <li>{@code {{run_id}}} —— 本次运行记录 ID</li>
 *   <li>{@code {{automation_name}}} —— 任务名</li>
 * </ul>
 *
 * <p>⚠️ <b>替换是「原样替换」而不是「正则全量替换」</b>:用户正文里如果本来就有一对
 * 双大括号(比如讲代码),被误当成占位符替换掉反而更糟 —— 所以只认上面这 5 个名字。
 */
@Service
public class AutomationTemplateService {

    /**
     * 占位符:本次运行时刻
     */
    public static final String PH_NOW = "{{now}}";

    /**
     * 占位符:上次运行时刻
     */
    public static final String PH_LAST_RUN_AT = "{{last_run_at}}";

    /**
     * 占位符:上次成功时刻
     */
    public static final String PH_LAST_SUCCESS_AT = "{{last_success_at}}";

    /**
     * 占位符:本次运行记录 ID
     */
    public static final String PH_RUN_ID = "{{run_id}}";

    /**
     * 占位符:任务名
     */
    public static final String PH_AUTOMATION_NAME = "{{automation_name}}";

    private static String iso(Instant value) {
        return value == null ? "" : value.toString();
    }

    /**
     * 渲染指令正文。
     *
     * @param automation 自动化任务
     * @param run        本次运行记录(可以为空)
     * @param now        本次运行时刻
     * @return 渲染后的指令;{@code instruction} 为空时返回空串
     */
    public String render(AiAutomationDO automation, AiAutomationRunDO run, Instant now) {
        if (automation == null || automation.getInstruction() == null) {
            return "";
        }
        String text = automation.getInstruction();
        text = text.replace(PH_NOW, iso(now));
        text = text.replace(PH_LAST_RUN_AT, iso(automation.getLastRunAt()));
        text = text.replace(PH_LAST_SUCCESS_AT, iso(automation.getLastSuccessAt()));
        text = text.replace(PH_RUN_ID, run == null || run.getId() == null ? "" : run.getId());
        text = text.replace(PH_AUTOMATION_NAME,
                automation.getName() == null ? "" : automation.getName());
        return text;
    }
}
