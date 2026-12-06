package com.smartqa.chat.model.vo.automation;

import com.smartqa.common.utils.JsonUtil;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 触发条件 —— 自动化「什么时候跑」。
 *
 * <p>两种类型:
 * <ul>
 *   <li>{@code cron} —— 周期跑。{@link #expr} 必填,<b>统一 6 段(秒起)</b>:
 *       {@code 秒 分 时 日 月 周},例如 {@code "0 0 9 * * MON-FRI"} = 工作日每天 9 点整。
 *       <br>⚠️ <b>本期不支持 {@code @daily} 这类 descriptor</b> —— 非法表达式一律抛业务异常(20054)。</li>
 *   <li>{@code once} —— 只跑一次。{@link #at} 必填(RFC3339,例如 {@code 2026-12-06T09:00:00Z})。</li>
 * </ul>
 *
 * <p>{@link #timezone} 是 IANA 时区名(如 {@code Asia/Shanghai}),空 = UTC。
 *
 * @see com.smartqa.chat.automation.service.AutomationTriggerService 校验与排期
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AutomationTriggerVO {

    /**
     * 触发类型:cron / once
     */
    private String type;

    /**
     * cron 表达式(6 段,秒起)—— type=cron 时必填
     */
    private String expr;

    /**
     * 一次性触发时间(RFC3339)—— type=once 时必填
     */
    private String at;

    /**
     * IANA 时区名(如 Asia/Shanghai);空 = UTC
     */
    private String timezone;

    /**
     * JSON 文本 → VO —— 库里 {@code trigger} 列(jsonb)读出来是字符串。
     *
     * @param json JSON 文本(可空)
     * @return 触发条件;解析不出来时返回 null
     */
    public static AutomationTriggerVO fromJson(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return JsonUtil.parseObject(json, AutomationTriggerVO.class);
        } catch (RuntimeException e) {
            // ⚠️ 库里的 JSON 坏了不该让整个列表 500 —— 这一条降级成「没有触发条件」
            return null;
        }
    }

    /**
     * VO → JSON 文本 —— 写回 {@code trigger} 列(jsonb)。
     *
     * @return JSON 文本;本对象为 null 时返回 null
     */
    public String toJson() {
        return this == null ? null : JsonUtil.toJsonString(this);
    }
}
