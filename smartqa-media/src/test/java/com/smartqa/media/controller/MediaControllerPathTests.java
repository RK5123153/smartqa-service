package com.smartqa.media.controller;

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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 路径映射的纯单测 —— <b>不起 Spring 上下文、不连数据库</b>,只反射读注解。
 *
 * <p>⚠️ 旧路径一条都不许再注册:网关靠 {@code RewritePath} 别名兜底一个周期,
 * 服务端自己留着旧路径就等于有两套入口,别名路线一改就静默分叉。
 *
 * <p>⚠️ <b>Controller 用类名反射加载,不写编译期引用</b>:本机 IDE 的 Java 语言服务
 * 也在往 {@code target/test-classes} 里编译,它对 media 模块的依赖解析不全,
 * 会把「同包的 Controller 类」判成「无法解析的类型」并写出一个带编译错误的 class,
 * 覆盖掉 Maven 编出来的那个 —— 表现是测试报
 * {@code Unresolved compilation problems: Text2ImgController cannot be resolved to a type}。
 * 用字符串类名加载就没有编译期引用,IDE 和 Maven 编出来的版本等价。
 */
class MediaControllerPathTests {

    /** 新路径全集(与 docs/api/API-UNIFICATION.md §3.5 逐条对应)。 */
    private static final Set<String> EXPECTED = Set.of(
            // Text2ImgController —— /v1/images(image 段与 domain 同词 → 删)
            "GET /v1/images/text2img",
            "POST /v1/images/text2img",
            "GET /v1/images/{name}",
            // Text2AudioController —— /v1/audios(audio 段与 domain 同词 → 删)
            "GET /v1/audios/text2audio",
            "POST /v1/audios/text2audio",
            "GET /v1/audios/{name}",
            "GET /v1/audios/voices",
            // Text2VideoController —— /v1/videos(file 段不是 domain 同词 → 保留)
            "GET /v1/videos/text2video",
            "POST /v1/videos/text2video",
            "GET /v1/videos/text2video/stream",
            "GET /v1/videos/task/{taskId}",
            "GET /v1/videos/file/{name}",
            // SpeechController —— /v1/speeches(speech 段与 domain 同词 → 删)
            "POST /v1/speeches",
            // MultimodalController —— /v1/multimodal-chats
            "GET /v1/multimodal-chats/generateStream",
            "POST /v1/multimodal-chats/generateStream",
            "GET /v1/multimodal-chats/generate"
    );

    /** 旧前缀 —— 一条都不许再出现在注册路径里。 */
    private static final String[] OLD_PREFIXES = {"/v9/ai", "/v10/ai", "/v11/ai", "/v12/ai", "/v2/ai"};

    private static final String[] CONTROLLERS = {
            "com.smartqa.media.controller.Text2ImgController",
            "com.smartqa.media.controller.Text2AudioController",
            "com.smartqa.media.controller.Text2VideoController",
            "com.smartqa.media.controller.SpeechController",
            "com.smartqa.media.controller.MultimodalController"
    };

    @Test
    @DisplayName("media 的 16 个端点全部注册在新路径上,不多不少")
    void allEndpointsOnNewPaths() {
        Set<String> actual = registeredPaths();

        assertEquals(new TreeSet<>(EXPECTED), new TreeSet<>(actual),
                "实际注册的端点和映射表对不上");
        assertEquals(16, actual.size(), "端点总数应该是 16(契约 §3.0.1)");
    }

    @Test
    @DisplayName("旧路径一条都不再注册")
    void noLegacyPathsRegistered() {
        for (String path : registeredPaths()) {
            for (String old : OLD_PREFIXES) {
                assertFalse(path.startsWith(old),
                        "还留着旧路径前缀 [" + old + "]: " + path);
            }
        }
    }

    @Test
    @DisplayName("同一路径 + 同一动词只注册一次(否则 Spring 启动 ambiguous mapping 直接失败)")
    void noAmbiguousMapping() {
        Set<String> seen = new LinkedHashSet<>();
        Set<String> dup = new LinkedHashSet<>();
        for (String p : registeredPaths()) {
            if (!seen.add(p)) {
                dup.add(p);
            }
        }
        assertTrue(dup.isEmpty(), "同一路径被注册了两次:" + dup);
    }

    /**
     * 反射读 {@code @RequestMapping} 注解,把「类级 base + 方法级 path + HTTP 动词」拼成一条。
     *
     * <p>不依赖 Spring 容器:注解本身带 {@code @AliasFor},用
     * {@link AnnotatedElementUtils} 合并出最终值,和运行时 Spring 看到的一致。
     */
    private static Set<String> registeredPaths() {
        Set<String> out = new LinkedHashSet<>();
        for (String className : CONTROLLERS) {
            Class<?> controller = load(className);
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
        // path 和 value 是 @AliasFor 关系,合并后可能只在其中一边有值
        String[] p = Arrays.stream(new String[][]{mapping.path(), mapping.value()})
                .flatMap(Arrays::stream)
                .distinct()
                .toArray(String[]::new);
        // 方法级路径为空(比如 POST /v1/speeches)时,用空串占位 —— 不能当成「没有端点」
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
