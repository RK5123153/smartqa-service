package com.smartqa.catalog.toolbox.controller;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 探测地址查找 —— <b>不连数据库</b>，不起 Spring 上下文。
 *
 * <p>盯的是「各分区把地址存的位置不一样」：向量库在 {@code connectionConfig.url}、
 * 存储后端在 {@code connection.endpoint}、联网搜索在 {@code parameters.baseUrl}。
 * 只查顶层的话，三个 test 端点恒返回「没填地址，测不了」—— 用户明明填了地址却测不了。
 */
class ToolboxEngineProbeUrlTests {

    /**
     * 控制器里那个私有查找器 —— 私有方法只能反射测，但正因为是私有才要测：
     * 它就是当年「只查顶层」的那个实现。
     */
    private static Method findProbeUrl() throws Exception {
        Method method = ToolboxEngineController.class.getDeclaredMethod("findProbeUrl", Object.class);
        method.setAccessible(true);
        return method;
    }

    @Test
    @DisplayName("顶层优先：endpoint → baseUrl → url")
    void topLevelWins() throws Exception {
        Method find = findProbeUrl();
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("endpoint", "https://top/endpoint");
        config.put("baseUrl", "https://top/base");
        config.put("url", "https://top/url");
        config.put("connection", Map.of("endpoint", "https://nested/endpoint"));

        assertEquals("https://top/endpoint", find.invoke(null, config),
                "顶层的 endpoint 应该优先于嵌套的");
    }

    @Test
    @DisplayName("顶层没有就往下递归：connectionConfig.url / connection.endpoint / parameters.baseUrl")
    void fallsBackToNested() throws Exception {
        Method find = findProbeUrl();

        Map<String, Object> vectorStore = new LinkedHashMap<>();
        vectorStore.put("engineType", "qdrant");
        vectorStore.put("connectionConfig", Map.of("url", "http://127.0.0.1:6334"));
        assertEquals("http://127.0.0.1:6334", find.invoke(null, vectorStore),
                "向量库的地址在 connectionConfig.url");

        Map<String, Object> storage = new LinkedHashMap<>();
        storage.put("provider", "minio");
        storage.put("connection", Map.of("mode", "s3", "endpoint", "http://127.0.0.1:9000"));
        assertEquals("http://127.0.0.1:9000", find.invoke(null, storage),
                "存储后端的地址在 connection.endpoint");

        Map<String, Object> webSearch = new LinkedHashMap<>();
        webSearch.put("provider", "brave");
        webSearch.put("parameters", Map.of("apiKey", "****", "baseUrl", "https://api.search.brave.com"));
        assertEquals("https://api.search.brave.com", find.invoke(null, webSearch),
                "联网搜索的地址在 parameters.baseUrl");
    }

    @Test
    @DisplayName("找不到就是找不到 —— 别把掩码或无关字段当地址")
    void returnsNullWhenNoAddress() throws Exception {
        Method find = findProbeUrl();

        Map<String, Object> noUrl = new LinkedHashMap<>();
        noUrl.put("provider", "minio");
        noUrl.put("connection", Map.of("bucketName", "smartqa", "accessKeyId", "****"));
        assertNull(find.invoke(null, noUrl), "没有地址就该是 null，好让接口回「没填地址，测不了」");

        // ⚠️ invoke(null, null) 会被当成「传了一个 null 的参数数组」= 零个参数，
        //    要传「一个 null 参数」必须显式 cast 成 Object
        assertNull(find.invoke(null, (Object) null));
        assertNull(find.invoke(null, Map.of()));
    }
}
