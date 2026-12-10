package com.smartqa.common.support;

import com.smartqa.common.utils.JsonUtil;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link LogRedactor} 的单元测试 —— 不连库、不起 Spring 上下文。
 *
 * <p>钉死四件事:键名命中要打码、值兜底要打码(键名不敏感时也兜住)、嵌套结构要递归、
 * 普通字段不能被误伤。漏一条就是明文凭据落盘。
 *
 * <p>⚠️ <b>断言口径:一律对「值」断言,不对整条 JSON 做子串检查</b>。
 * 早先两条测试用单字符哨兵(如 {@code "y"})去查整条 JSON,而键名 {@code apiKey} 里就有字母 y ——
 * 断言永远挂,而且真漏一个短值它也判不出来。现在统一:把脱敏后的 JSON 解析开、收集所有叶子值,
 * 再检查「没有哪个值里含哨兵」。这样短值泄露也抓得到,键名也不会再误伤断言。
 */
class LogRedactorTests {

    /**
     * 密钥形态样本 —— 原先是实测从 deploy 日志里扫出来的真 key，2026-12-10 换成等长的假串。
     *
     * <p>🔴 **不要还原成真 key**：本仓库是 public，真 key 进了版本库就等于永久公开。
     * 脱敏只认「形态」({@code sk-} + ≥16 位)，与具体字符无关 —— 假串照样覆盖同一条代码路径。
     */
    private static final String LEAKED_KEY = "sk-fakeAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA";

    private static final String JWT = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ1XzEifQ.c2lnbmF0dXJl";

    @Test
    @DisplayName("键名命中:key / token / secret / password / pwd / credential / auth / sign 一律打码")
    void sensitiveKeyNames() {
        String json = """
                {"apiKey":"__LEAK_SENTINEL_1__","access_token":"__LEAK_SENTINEL_2__",
                 "clientSecret":"__LEAK_SENTINEL_3__","password":"__LEAK_SENTINEL_4__",
                 "passwd":"__LEAK_SENTINEL_5__","pwd":"__LEAK_SENTINEL_6__",
                 "credential":"__LEAK_SENTINEL_7__","Authorization":"__LEAK_SENTINEL_8__",
                 "signature":"__LEAK_SENTINEL_9__"}
                """;

        String redacted = LogRedactor.redact(json);

        // 9 个敏感键 → 9 个叶子值,每一个都必须是 ****
        assertAllValuesAreMask(redacted, 9);
        assertNoValueContains(redacted,
                "__LEAK_SENTINEL_1__", "__LEAK_SENTINEL_2__", "__LEAK_SENTINEL_3__",
                "__LEAK_SENTINEL_4__", "__LEAK_SENTINEL_5__", "__LEAK_SENTINEL_6__",
                "__LEAK_SENTINEL_7__", "__LEAK_SENTINEL_8__", "__LEAK_SENTINEL_9__");
    }

    @Test
    @DisplayName("键名大小写不敏感(API_KEY / ApiKey / apiKey 都算)")
    void keyNameCaseInsensitive() {
        String redacted = LogRedactor.redact(
                "{\"API_KEY\":\"__LEAK_A__\",\"ApiKey\":\"__LEAK_B__\",\"apiKey\":\"__LEAK_C__\"}");

        assertAllValuesAreMask(redacted, 3);
        assertNoValueContains(redacted, "__LEAK_A__", "__LEAK_B__", "__LEAK_C__");
    }

    @Test
    @DisplayName("值兜底:键名不敏感,但值里出现 sk-xxxx / JWT 也要打码")
    void valueFallback() {
        String json = "{\"note\":\"顺手记一下 " + LEAKED_KEY + "\",\"remark\":\"token 是 " + JWT + "\"}";

        String redacted = LogRedactor.redact(json);

        assertNoValueContains(redacted, LEAKED_KEY, JWT);
        assertTrue(redacted.contains(LogRedactor.MASK), redacted);
        // 非敏感部分原样保留(日志还要能用来排查)
        assertTrue(redacted.contains("顺手记一下"), redacted);
        assertTrue(redacted.contains("token 是"), redacted);
    }

    @Test
    @DisplayName("嵌套:对象里的对象、数组里的对象都要递归")
    void nestedStructures() {
        String json = """
                {"user":{"name":"张三","password":"__LEAK_PWD__"},
                 "items":[{"secret":"__LEAK_SECRET__"},{"plain":"__KEEP_PLAIN__"},{"apiKey":"__LEAK_KEY__"}],
                 "matrix":[[{"token":"__LEAK_TOKEN__"}]]}
                """;

        String redacted = LogRedactor.redact(json);

        assertNoValueContains(redacted, "__LEAK_PWD__", "__LEAK_SECRET__", "__LEAK_KEY__", "__LEAK_TOKEN__");
        // 普通字段不能被误伤
        assertTrue(leafValues(redacted).contains("张三"), redacted);
        assertTrue(leafValues(redacted).contains("__KEEP_PLAIN__"), redacted);
        assertEquals(4, countMaskValues(redacted), redacted);
    }

    @Test
    @DisplayName("普通字段不受影响:字符串 / 数字 / 布尔 / null 原样保留")
    void plainFieldsUntouched() {
        String json = "{\"name\":\"张三\",\"count\":3,\"flag\":true,\"nothing\":null,\"list\":[1,2,3]}";

        String redacted = LogRedactor.redact(json);

        List<Object> values = leafValues(redacted);
        assertTrue(values.contains("张三"), redacted);
        assertTrue(values.contains(3), redacted);
        assertTrue(values.contains(Boolean.TRUE), redacted);
        assertTrue(values.contains(null), redacted);
        assertEquals(0, countMaskValues(redacted), "不该有任何打码:" + redacted);
    }

    @Test
    @DisplayName("短 sk- 不算密钥(避免把 sk-123 这种普通串误伤)")
    void shortSkNotMasked() {
        String redacted = LogRedactor.redact("{\"note\":\"sk-abc\"}");

        assertTrue(leafValues(redacted).contains("sk-abc"), redacted);
        assertEquals(0, countMaskValues(redacted), redacted);
    }

    @Test
    @DisplayName("敏感键的值是数字 / 对象也整块打码")
    void sensitiveKeyAnyValueType() {
        String redacted = LogRedactor.redact(
                "{\"token\":12345,\"credential\":{\"a\":1,\"b\":[2,3]},\"key\":null}");

        assertAllValuesAreMask(redacted, 3);
        assertNoValueContains(redacted, "12345", "1", "2", "3");
    }

    @Test
    @DisplayName("解析不了 → 返回 null(调用方必须丢弃整条日志,不许打原文)")
    void unparsableReturnsNull() {
        assertNull(LogRedactor.redact("这不是 JSON"));
        assertNull(LogRedactor.redact("{\"a\":"));
    }

    @Test
    @DisplayName("null / 空串 → {}")
    void blankInput() {
        assertEquals("{}", LogRedactor.redact(null));
        assertEquals("{}", LogRedactor.redact(""));
        assertEquals("{}", LogRedactor.redact("   "));
    }

    @Test
    @DisplayName("maskValue:只换掉像凭据的片段,其余原样")
    void maskValueKeepsSurroundings() {
        assertEquals("前 " + LogRedactor.MASK + " 后",
                LogRedactor.maskValue("前 " + LEAKED_KEY + " 后"));
        assertEquals("Bearer " + LogRedactor.MASK, LogRedactor.maskValue("Bearer " + JWT));
        assertEquals("普通文本", LogRedactor.maskValue("普通文本"));
        assertNull(LogRedactor.maskValue(null));
        assertEquals("", LogRedactor.maskValue(""));
    }

    @Test
    @DisplayName("isSensitiveKey:命中与不命中")
    void isSensitiveKey() {
        assertTrue(LogRedactor.isSensitiveKey("apiKey"));
        assertTrue(LogRedactor.isSensitiveKey("API_KEY"));
        assertTrue(LogRedactor.isSensitiveKey("refresh_token"));
        assertTrue(LogRedactor.isSensitiveKey("clientSecret"));
        assertTrue(LogRedactor.isSensitiveKey("PASSWORD"));
        assertTrue(LogRedactor.isSensitiveKey("authorization"));
        assertFalse(LogRedactor.isSensitiveKey("name"));
        assertFalse(LogRedactor.isSensitiveKey("id"));
        assertFalse(LogRedactor.isSensitiveKey(null));
        assertFalse(LogRedactor.isSensitiveKey("  "));
    }

    @Test
    @DisplayName("脱敏后的 JSON 仍是合法 JSON、结构没被破坏")
    void structurePreserved() {
        String redacted = LogRedactor.redact("{\"a\":{\"b\":[{\"password\":\"__LEAK__\"}]}}");
        Map<String, Object> parsed = JsonUtil.parseMap(redacted, String.class, Object.class);

        assertNotNull(parsed);
        assertTrue(parsed.containsKey("a"));
        @SuppressWarnings("unchecked")
        List<Object> b = (List<Object>) ((Map<String, Object>) parsed.get("a")).get("b");
        assertEquals(LogRedactor.MASK, ((Map<?, ?>) b.get(0)).get("password"));
    }

    // ──────────── 断言工具(一律针对「值」)────────────

    /** 把 JSON 解析开,收集所有叶子值(字符串 / 数字 / 布尔 / null) */
    private static List<Object> leafValues(String json) {
        assertNotNull(json, "脱敏结果不该是 null");
        Object tree = JsonUtil.mapper().readValue(json, Object.class);
        List<Object> leaves = new ArrayList<>();
        collectLeaves(tree, leaves);
        return leaves;
    }

    private static void collectLeaves(Object node, List<Object> out) {
        if (node instanceof Map<?, ?> map) {
            for (Object value : map.values()) {
                collectLeaves(value, out);
            }
        } else if (node instanceof List<?> list) {
            for (Object value : list) {
                collectLeaves(value, out);
            }
        } else {
            out.add(node);
        }
    }

    /** 没有任何一个「值」里含这些哨兵 —— 短值泄露也抓得到 */
    private static void assertNoValueContains(String redacted, String... sentinels) {
        for (Object leaf : leafValues(redacted)) {
            String text = String.valueOf(leaf);
            for (String sentinel : sentinels) {
                assertFalse(text.contains(sentinel),
                        "脱敏后不该出现 " + sentinel + " —— 实际值:" + text + " / 全文:" + redacted);
            }
        }
    }

    /** 所有叶子值都必须是 ****,且个数对得上 */
    private static void assertAllValuesAreMask(String redacted, int expectedCount) {
        List<Object> values = leafValues(redacted);
        assertEquals(expectedCount, values.size(), "叶子值个数对不上:" + redacted);
        for (Object value : values) {
            assertEquals(LogRedactor.MASK, value, "敏感键的值必须整块打码:" + redacted);
        }
    }

    private static int countMaskValues(String redacted) {
        int count = 0;
        for (Object value : leafValues(redacted)) {
            if (LogRedactor.MASK.equals(value)) {
                count++;
            }
        }
        return count;
    }
}
