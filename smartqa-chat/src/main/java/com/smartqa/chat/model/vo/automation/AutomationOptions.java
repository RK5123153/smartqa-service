package com.smartqa.chat.model.vo.automation;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 自动化任务四个枚举字段的<b>取值域</b> —— 服务层校验和前端下拉共用同一份。
 *
 * <p>⚠️ 这四个字段以前<b>既不校验也不暴露取值域</b>:传什么字符串都能 200 落库,
 * 前端因为不知道合法值有哪些,只敢做自由文本输入,用户填错了后端也不拦。
 * 现在:写入时校验(非法值拒),并通过 {@code GET /v13/automation/options} 把取值域下发给前端。
 *
 * <p>取值和 WeKnora 的 {@code internal/application/service/automation.go} 保持一致
 * (那四个 case 分支就是它的校验),也和自己已有的常量对得上
 * ({@code AutomationRunService.SESSION_MODE_PER_RUN} 等),所以<b>存量数据不受影响</b> ——
 * 校验只在 create / update 时做,已经落库的行照常读。
 */
public final class AutomationOptions {

    private AutomationOptions() {
    }

    /** 会话模式:每次运行开新会话 / 复用固定会话 */
    public static final List<Map<String, String>> SESSION_MODES = List.of(
            option("per_run", "每次运行新建会话"),
            option("persistent", "复用同一个会话"));

    /** 错过策略:错过就跳过 / 补跑一次 */
    public static final List<Map<String, String>> MISFIRE_POLICIES = List.of(
            option("skip", "跳过"),
            option("run_once", "补跑一次"));

    /** 重叠策略:上一轮没跑完就跳过 / 排队 */
    public static final List<Map<String, String>> OVERLAP_POLICIES = List.of(
            option("skip", "跳过本次"),
            option("queue", "排队等待"));

    /** 权限档位:只读 / 需要确认 / 可写 */
    public static final List<Map<String, String>> ACCESS_LEVELS = List.of(
            option("read_only", "只读"),
            option("confirm", "需要确认"),
            option("auto_write", "可自动写入"));

    private static Map<String, String> option(String value, String label) {
        Map<String, String> item = new LinkedHashMap<>();
        item.put("value", value);
        item.put("label", label);
        return item;
    }

    /**
     * 取值域 —— {@code GET /v13/automation/options} 的响应体。
     *
     * <p>每一项是 {@code {value, label}}:前端直接拿去渲染下拉,不用自己维护一份中文文案。
     */
    public static Map<String, Object> asMap() {
        Map<String, Object> options = new LinkedHashMap<>();
        options.put("sessionModes", SESSION_MODES);
        options.put("misfirePolicies", MISFIRE_POLICIES);
        options.put("overlapPolicies", OVERLAP_POLICIES);
        options.put("accessLevels", ACCESS_LEVELS);
        return options;
    }

    /**
     * 校验一个枚举值 —— 合法返回原值,非法返回 null(让调用方抛错)。
     *
     * @param value    待校验的值(空串 / null 视为「没传」,由调用方走默认值)
     * @param allowed  合法取值列表
     */
    public static String validate(String value, List<Map<String, String>> allowed) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        for (Map<String, String> item : allowed) {
            if (trimmed.equals(item.get("value"))) {
                return trimmed;
            }
        }
        return null;
    }

    /** 把取值域拼成一句中文提示,给错误 message 用 */
    public static String describe(List<Map<String, String>> allowed) {
        StringBuilder sb = new StringBuilder();
        for (Map<String, String> item : allowed) {
            if (sb.length() > 0) {
                sb.append(" / ");
            }
            sb.append(item.get("value"));
        }
        return sb.toString();
    }
}
