package com.smartqa.catalog.toolbox.service;

import com.smartqa.catalog.toolbox.controller.ToolboxEngineController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 引擎配置写入侧的纯逻辑测试 —— <b>不连数据库</b>，不起 Spring 上下文。
 *
 * <p>盯的是两件事，都是出过事故的地方：
 * <ol>
 *   <li><b>显式 false 必须落库</b>：开关关掉传过来的就是 false，丢了就等于「再也关不掉」；
 *       而且存的必须是真 Boolean —— 读取侧靠类型区分「没配过」和「显式关掉」，存成字符串就废了。</li>
 *   <li><b>掩码不能被弄坏</b>：布尔开关不能被密钥启发式误伤，字符串密钥该抽走还得抽走。</li>
 * </ol>
 *
 * <p>⚠️ 上一轮那个「10 个布尔开关不落库」的修复<b>从来没编译过</b>，所以没人发现它把值丢了。
 * 这个类就是防这种「写了但从没跑过」的代码再溜进来。
 */
class ToolboxEngineConfigTests {

    /**
     * 控制器里那个只收 String 的 putIfPresent —— 用反射拿 Boolean 重载。
     *
     * <p>私有方法只能反射，但正因为是私有才要测：它就是当年把 Boolean 传给 String 版、
     * 编译不过的那一行。
     */
    private static Method putIfPresentBoolean() throws Exception {
        Method method = ToolboxEngineController.class.getDeclaredMethod(
                "putIfPresent", Map.class, String.class, Boolean.class);
        method.setAccessible(true);
        return method;
    }

    /** 读取侧那个「没配过 vs 显式关掉」的区分器 */
    private static Method asBooleanMethod() throws Exception {
        Method method = ToolboxEngineController.class.getDeclaredMethod("asBoolean", Object.class);
        method.setAccessible(true);
        return method;
    }

    @Test
    @DisplayName("显式 false 落库，null 不落库")
    void putIfPresentKeepsExplicitFalse() throws Exception {
        Method put = putIfPresentBoolean();
        Map<String, Object> config = new LinkedHashMap<>();

        put.invoke(null, config, "mineruEnableFormula", Boolean.FALSE);
        put.invoke(null, config, "mineruEnableTable", Boolean.TRUE);
        put.invoke(null, config, "mineruEnableOcr", null);

        assertEquals(Boolean.FALSE, config.get("mineruEnableFormula"),
                "显式关掉的开关必须落库 —— 丢了就再也关不掉");
        assertEquals(Boolean.TRUE, config.get("mineruEnableTable"));
        assertFalse(config.containsKey("mineruEnableOcr"),
                "没配过的开关不能凭空造一个 false 出来");
    }

    @Test
    @DisplayName("存进去的 false 读回来还是 false，不能退化成 null")
    void falseSurvivesWriteReadRoundTrip() throws Exception {
        Method put = putIfPresentBoolean();
        Method read = asBooleanMethod();
        Map<String, Object> config = new LinkedHashMap<>();

        put.invoke(null, config, "paddleocrVlUseSealRecognition", Boolean.FALSE);

        assertEquals(Boolean.FALSE, read.invoke(null, config.get("paddleocrVlUseSealRecognition")),
                "「显式关掉」读回来必须是 false，不能是 null（null = 没配过，前端就分不清了）");
        assertNull(read.invoke(null, config.get("neverConfigured")),
                "「没配过」读回来必须是 null");
    }

    @Test
    @DisplayName("深合并时显式 false 覆盖已有的 true")
    void mergeConfigLetsFalseWin() {
        Map<String, Object> existing = new LinkedHashMap<>();
        existing.put("mineruEnableOcr", Boolean.TRUE);
        existing.put("mineruEnableTable", Boolean.TRUE);

        Map<String, Object> incoming = new LinkedHashMap<>();
        incoming.put("mineruEnableOcr", Boolean.FALSE);
        // mineruEnableTable 没传 —— 前端表单没渲染的字段不传，得保住旧值

        Map<String, Object> merged = ToolboxEngineConfigService.mergeConfig(existing, incoming);

        assertEquals(Boolean.FALSE, merged.get("mineruEnableOcr"),
                "显式关掉必须覆盖掉之前开的");
        assertEquals(Boolean.TRUE, merged.get("mineruEnableTable"),
                "没传的键要保住旧值 —— 深合并不是整体替换");
    }

    @Test
    @DisplayName("布尔开关不被密钥启发式误伤，字符串密钥照旧抽走并掩码")
    void extractSecretsIgnoresBooleansButStillMasksStrings() {
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("mineruEnableFormula", Boolean.FALSE);
        config.put("mineruApiKey", "sk-plain-0123456789");

        Map<String, String> secrets = ToolboxEngineConfigService.extractSecrets(config);

        assertEquals(Boolean.FALSE, config.get("mineruEnableFormula"),
                "布尔开关不能进掩码分支 —— 它不是秘密");
        assertEquals("sk-plain-0123456789", secrets.get("mineruApiKey"));
        assertTrue(String.valueOf(config.get("mineruApiKey")).contains("****"),
                "落库的必须是掩码，不能是明文");
    }

    @Test
    @DisplayName("嵌套一层的密钥照样抽走（connectionConfig 这类）")
    void extractSecretsReachesNestedMaps() {
        Map<String, Object> connection = new LinkedHashMap<>();
        connection.put("apiKey", "sk-nested-0123456789");
        connection.put("endpoint", "https://example.com");
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("connectionConfig", connection);

        Map<String, String> secrets = ToolboxEngineConfigService.extractSecrets(config);

        assertEquals("sk-nested-0123456789", secrets.get("apiKey"));
        assertEquals("https://example.com", config.get("connectionConfig") == null
                ? null
                : ((Map<?, ?>) config.get("connectionConfig")).get("endpoint"),
                "非密钥字段不能被顺手抽走");
    }
}
