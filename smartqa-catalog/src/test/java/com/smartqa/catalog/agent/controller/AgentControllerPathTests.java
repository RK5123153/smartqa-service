package com.smartqa.catalog.agent.controller;

import com.smartqa.catalog.controller.InternalCatalogController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import java.lang.reflect.Method;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 智能体端点的路径映射测试 —— <b>纯反射</b>,不连数据库、不起 Spring 上下文。
 *
 * <p>盯的是「搬路径时有没有少搬一个 / 拼错一个」:编译期发现不了这种错,
 * 少搬一个端点要到运行时 404 才暴露出来。
 *
 * <p>契约见 {@code docs/api/API-UNIFICATION.md} §3.1 第 3 行:
 * {@code /v13/agent/**} → {@code /v1/agents/**},方法段一字不改。
 */
class AgentControllerPathTests {

    /**
     * 期望的端点全集 —— 13 条,方法段与旧路径逐字对应。
     */
    private static final Set<String> EXPECTED = new LinkedHashSet<>(Set.of(
            "POST /v1/agents/list",
            "POST /v1/agents/detail",
            "POST /v1/agents/create",
            "POST /v1/agents/update",
            "POST /v1/agents/delete",
            "POST /v1/agents/copy",
            "POST /v1/agents/toggle",
            "POST /v1/agents/favorite/list",
            "POST /v1/agents/favorite/toggle",
            "POST /v1/agents/suggested-questions",
            "GET /v1/agents/placeholders",
            "GET /v1/agents/type-presets",
            "GET /v1/agents/tools"));

    /**
     * 扫出控制器里实际注册的「HTTP 方法 + 完整路径」。
     */
    private static Set<String> actualEndpoints() {
        RequestMapping classMapping = AgentController.class.getAnnotation(RequestMapping.class);
        assertNotNull(classMapping, "AgentController 必须有类级 @RequestMapping");
        assertEquals(1, classMapping.value().length, "类级 @RequestMapping 只应有一个 base");
        String base = classMapping.value()[0];

        Set<String> found = new LinkedHashSet<>();
        for (Method method : AgentController.class.getDeclaredMethods()) {
            PostMapping post = method.getAnnotation(PostMapping.class);
            if (post != null) {
                for (String path : post.value()) {
                    found.add("POST " + join(base, path));
                }
                continue;
            }
            GetMapping get = method.getAnnotation(GetMapping.class);
            if (get != null) {
                for (String path : get.value()) {
                    found.add("GET " + join(base, path));
                }
            }
        }
        return found;
    }

    private static String join(String base, String path) {
        if (path == null || path.isEmpty()) {
            return base;
        }
        return base.endsWith("/") ? base.substring(0, base.length() - 1) + path : base + path;
    }

    @Test
    @DisplayName("13 个端点全部挂在 /v1/agents 下,一个不多一个不少")
    void allEndpointsMovedToV1Agents() {
        Set<String> actual = actualEndpoints();

        Set<String> missing = new TreeSet<>(EXPECTED);
        missing.removeAll(actual);
        assertTrue(missing.isEmpty(), "漏搬的端点:" + missing);

        Set<String> extra = new TreeSet<>(actual);
        extra.removeAll(EXPECTED);
        assertTrue(extra.isEmpty(), "多出来的端点:" + extra);

        assertEquals(13, actual.size(), "端点总数必须是 13");
    }

    @Test
    @DisplayName("旧路径 /v13/agent/** 不再注册")
    void oldPathIsGone() {
        for (String endpoint : actualEndpoints()) {
            assertFalse(endpoint.contains("/v13/"), "还挂着旧前缀:" + endpoint);
        }
        RequestMapping classMapping = AgentController.class.getAnnotation(RequestMapping.class);
        assertFalse(classMapping.value()[0].startsWith("/v13"), "类级 base 还是旧前缀");
    }

    @Test
    @DisplayName("方法段一字未改(只换前缀,不删段不改动词)")
    void methodSegmentsUnchanged() {
        // 旧路径的方法段 → 新路径必须逐字对得上,不能顺手删段或改动词
        Set<String> expected = new TreeSet<>(EXPECTED);
        Set<String> actual = new TreeSet<>(actualEndpoints());
        assertEquals(expected, actual);
    }

    @Test
    @DisplayName("服务间读取端点挂在 /internal/catalog/agents 下,不混进对外路径")
    void internalEndpointIsUnderInternalPrefix() {
        RequestMapping classMapping = InternalCatalogController.class.getAnnotation(RequestMapping.class);
        assertNotNull(classMapping, "InternalCatalogController 必须有类级 @RequestMapping");
        assertEquals("/internal/catalog", classMapping.value()[0]);

        Method agent = null;
        for (Method method : InternalCatalogController.class.getDeclaredMethods()) {
            if (method.getAnnotation(GetMapping.class) != null
                    && "/agents/{id}".equals(method.getAnnotation(GetMapping.class).value()[0])) {
                agent = method;
            }
        }
        assertNotNull(agent, "internal 端点 GET /internal/catalog/agents/{id} 必须注册");
        assertFalse("/internal/catalog/agents/{id}".startsWith("/v1/"),
                "内部端点不许挂在对外前缀下");
    }
}
