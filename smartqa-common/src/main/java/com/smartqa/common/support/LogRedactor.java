package com.smartqa.common.support;

import com.smartqa.common.utils.JsonUtil;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 日志脱敏 —— 把 JSON 里「看起来是凭据」的东西换成 {@link #MASK}。
 *
 * <p>🔴 <b>为什么要有它</b>:{@code ApiOperationLogAspect} 会把接口的<b>入参和出参整个打进日志</b>,
 * 而签发密钥接口的出参里是<b>明文 token(只出现这一次)</b>、登录接口的入参里是明文密码 ——
 * 不脱敏就等于把凭据写进磁盘。实测已经在 {@code docs/deploy} 的日志里扫出过两把明文 API 密钥。
 *
 * <p>两种判定(<b>都要</b>,互补):
 * <ol>
 *   <li><b>键名命中</b>:键名匹配 {@code .*(key|token|secret|password|passwd|pwd|credential|auth|sign).*}
 *       (与 catalog 的 {@code ToolboxSecretCipher} 同一套启发式)→ 整个值换成 {@link #MASK},
 *       不管值是字符串、数字还是对象;</li>
 *   <li><b>值兜底</b>:任意字符串值里出现 {@code sk-xxxx}(≥16 位)或 JWT 三段式({@code eyJ...})→ 命中片段换成
 *       {@link #MASK}。键名不敏感时也能兜住(比如 {@code {"note":"顺手记一下 sk-xxxx"}})。</li>
 * </ol>
 *
 * <p>⚠️ <b>已知误判</b>:键名是启发式, {@code keyword}(搜索关键字)这类键也会被打码 ——
 * 宁可多打码,不可漏一个(漏一个就是明文落盘)。真影响排查时再收窄成「精确键名 + 词边界」。
 *
 * <p>⚠️ <b>不依赖任何业务模块</b>:common 是唯一被依赖方,不能反向依赖 catalog / memory 的脱敏实现。
 *
 * <p>⚠️ <b>顺序必须是「先脱敏、再截断」</b>:反过来会把密钥截成半截(照样能认出前缀)。
 */
public final class LogRedactor {

    /** 打码后替换成的值 */
    public static final String MASK = "****";

    /**
     * 「看起来像密钥」的键名 —— 与 catalog {@code ToolboxSecretCipher#SECRET_KEY_PATTERN} 保持同一套口径。
     */
    private static final Pattern SENSITIVE_KEY_PATTERN = Pattern.compile(
            ".*(key|token|secret|password|passwd|pwd|credential|auth|sign).*",
            Pattern.CASE_INSENSITIVE);

    /** 值兜底 ①:本项目 API 密钥的前缀 {@code sk-} + 至少 16 位 */
    private static final Pattern SK_VALUE_PATTERN = Pattern.compile("sk-[A-Za-z0-9_\\-]{16,}");

    /** 值兜底 ②:JWT 三段式(header 以 eyJ 开头) */
    private static final Pattern JWT_VALUE_PATTERN = Pattern.compile(
            "eyJ[A-Za-z0-9_\\-]*\\.[A-Za-z0-9_\\-]+\\.[A-Za-z0-9_\\-]*");

    private LogRedactor() {
    }

    /**
     * 键名像不像凭据。
     *
     * @param key 键名(大小写不敏感)
     * @return 像 → true
     */
    public static boolean isSensitiveKey(String key) {
        return key != null && !key.isBlank() && SENSITIVE_KEY_PATTERN.matcher(key).matches();
    }

    /**
     * 值兜底 —— 把字符串里像凭据的片段换成 {@link #MASK}(其余内容原样保留)。
     *
     * @param value 任意字符串(可为 null)
     * @return 脱敏后的字符串
     */
    public static String maskValue(String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        String masked = SK_VALUE_PATTERN.matcher(value).replaceAll(MASK);
        return JWT_VALUE_PATTERN.matcher(masked).replaceAll(MASK);
    }

    /**
     * 对一段 JSON 文本做递归脱敏。
     *
     * @param json JSON 文本
     * @return 脱敏后的 JSON 文本;{@code json} 为 null/空返回 {@code "{}"};
     *         <b>解析不了返回 {@code null}</b> —— 调用方必须丢弃整条日志,
     *         不许把没脱敏的原文落盘
     */
    public static String redact(String json) {
        if (json == null || json.isBlank()) {
            return "{}";
        }
        try {
            Object tree = JsonUtil.mapper().readValue(json, Object.class);
            return JsonUtil.toJsonString(redactNode(tree));
        } catch (RuntimeException e) {
            // 解析不了 → 宁可丢日志,也不能把原文打出去
            return null;
        }
    }

    /**
     * 递归脱敏一棵「普通 Java 结构」(Map / List / String / Number / Boolean / null)。
     *
     * <p>故意返回新对象而不是原地改:Jackson 给的 Map 未必支持 setValue。
     */
    private static Object redactNode(Object node) {
        if (node instanceof Map<?, ?> map) {
            Map<String, Object> result = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                String key = String.valueOf(entry.getKey());
                // ⚠️ 键名命中 → 整个值打码(不管它是字符串、数字还是一整棵子树)
                result.put(key, isSensitiveKey(key) ? MASK : redactNode(entry.getValue()));
            }
            return result;
        }
        if (node instanceof List<?> list) {
            List<Object> result = new ArrayList<>(list.size());
            for (Object item : list) {
                result.add(redactNode(item));
            }
            return result;
        }
        if (node instanceof String text) {
            return maskValue(text);
        }
        // 数字 / 布尔 / null:没有可脱敏的东西
        return node;
    }
}
