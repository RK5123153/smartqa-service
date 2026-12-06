package com.smartqa.retrieval.controller;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.bind.annotation.RequestMapping;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 路径映射的纯单测 —— 检索是<b>内部接口</b>,路径本轮<b>不变</b>({@code /internal/retrieval})。
 *
 * <p>⚠️ 这个测试的用处是「钉住不变」:网关对 {@code /internal/**} 一律 403,
 * 服务端路径一旦被人改成 {@code /v1/**} 就会漏到公网上 —— 靠这个断言拦。
 *
 * <p>⚠️ <b>Controller 用类名反射加载</b>:本机 IDE 的 Java 语言服务也在往
 * {@code target/test-classes} 里编译,依赖解析不全时会写出带编译错误的 class 覆盖掉
 * Maven 编出来的那个。用字符串类名加载就没有编译期引用。
 */
class RetrievalControllerPathTests {

    private static final Set<String> EXPECTED = Set.of(
            "POST /internal/retrieval/search",
            "POST /internal/retrieval/projection",
            "DELETE /internal/retrieval/projection/{mdStorageId}"
    );

    private static final String CONTROLLER = "com.smartqa.retrieval.controller.RetrievalController";

    @Test
    @DisplayName("检索的 3 个内部端点路径不变(网关靠 /internal/** 403 拦截)")
    void internalPathsUnchanged() {
        Set<String> actual = registeredPaths();

        assertEquals(new TreeSet<>(EXPECTED), new TreeSet<>(actual),
                "检索是内部接口,路径不能改 —— 改了会漏到公网");
        assertEquals(3, actual.size(), "端点总数应该是 3(契约 §3.0.1)");
    }

    @Test
    @DisplayName("一条都不许挂在 /v1 下")
    void neverUnderV1() {
        for (String path : registeredPaths()) {
            assertTrue(path.contains("/internal/retrieval"),
                    "内部端点跑到了非 /internal 路径上:" + path);
        }
    }

    private static Set<String> registeredPaths() {
        Set<String> out = new LinkedHashSet<>();
        Class<?> controller = load(CONTROLLER);
        RequestMapping classMapping = AnnotatedElementUtils.findMergedAnnotation(controller, RequestMapping.class);
        String base = classMapping == null ? "" : firstPath(classMapping);
        for (Method method : controller.getDeclaredMethods()) {
            RequestMapping methodMapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
            if (methodMapping == null) {
                continue;
            }
            for (String suffix : paths(methodMapping)) {
                for (String verb : verbs(methodMapping)) {
                    out.add(verb + " " + normalize(base + suffix));
                }
            }
        }
        return out;
    }

    private static Class<?> load(String className) {
        try {
            return Class.forName(className);
        }
        catch (ClassNotFoundException e) {
            throw new AssertionError("找不到 Controller 类:" + className, e);
        }
    }

    private static String firstPath(RequestMapping mapping) {
        String[] p = paths(mapping);
        return p.length == 0 ? "" : p[0];
    }

    private static String[] paths(RequestMapping mapping) {
        String[] p = Arrays.stream(new String[][]{mapping.path(), mapping.value()})
                .flatMap(Arrays::stream)
                .distinct()
                .toArray(String[]::new);
        // 方法级路径为空时用空串占位
        return p.length == 0 ? new String[]{""} : p;
    }

    private static String[] verbs(RequestMapping mapping) {
        if (mapping.method().length == 0) {
            // 没写 method = 匹配所有动词
            return new String[]{"*"};
        }
        return Arrays.stream(mapping.method()).map(Enum::name).toArray(String[]::new);
    }

    private static String normalize(String path) {
        if (path.isEmpty()) {
            return "/";
        }
        String p = path.startsWith("/") ? path : "/" + path;
        while (p.length() > 1 && p.endsWith("/")) {
            p = p.substring(0, p.length() - 1);
        }
        return p;
    }
}
