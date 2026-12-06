package com.smartqa.chat.model.vo.automation;

import com.smartqa.common.utils.JsonUtil;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 运行限制 —— 一次运行最多跑多久。
 *
 * <p>⚠️ 语义同 WeKnora:{@code maxDurationMinutes} <b>不含</b>排队和等审批的时间 ——
 * 只算「模型真的在跑」的那一段。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AutomationLimitsVO {

    /**
     * 单次运行最长时长(分钟);null = 不限
     */
    private Integer maxDurationMinutes;

    /**
     * JSON 文本 → VO —— 库里 {@code limits} 列(jsonb)读出来是字符串。
     *
     * @param json JSON 文本(可空)
     * @return 限制;解析不出来时返回 null
     */
    public static AutomationLimitsVO fromJson(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return JsonUtil.parseObject(json, AutomationLimitsVO.class);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * VO → JSON 文本 —— 写回 {@code limits} 列(jsonb)。
     *
     * @return JSON 文本;本对象为 null 时返回 null
     */
    public String toJson() {
        return this == null ? null : JsonUtil.toJsonString(this);
    }
}
