package com.smartqa.chat.model.vo.automation;

import com.smartqa.common.utils.JsonUtil;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 通知附加数据(jsonb)与 Map 之间的转换。
 *
 * <p>⚠️ 单独一个类而不是塞进 {@link NotificationVO}:那是「jsonb ↔ Map」的通用活儿,
 * 和通知本身没关系。
 */
final class PayloadSupport {

    private PayloadSupport() {
    }

    /**
     * JSON 文本 → Map。
     *
     * @param json JSON 文本(可空)
     * @return Map;解析不出来时返回空 Map(不返回 null —— 前端拿 null 会炸)
     */
    static Map<String, Object> fromJson(String json) {
        if (json == null || json.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            Map<String, Object> map = JsonUtil.parseMap(json, String.class, Object.class);
            return map == null ? new LinkedHashMap<>() : map;
        } catch (RuntimeException e) {
            return new LinkedHashMap<>();
        }
    }
}
