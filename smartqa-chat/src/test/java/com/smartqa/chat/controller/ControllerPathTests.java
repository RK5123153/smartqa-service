package com.smartqa.chat.controller;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 接口路径的三条规矩:<b>一个接口只留一个路径</b>、<b>一个 domain 只归一个 Controller 类</b>、
 * <b>同一个「方法 + 完整路径」不许出现两次</b>。
 *
 * <p>⚠️ <b>为什么盯着这件事</b>:同一个操作挂着两条路径(比如 {@code /file/upload-chunk}
 * 和 {@code /file/chunk})看着像「多给了个兼容」,实际有三个坏处:
 * <ol>
 *   <li>接口文档(Scalar / OpenAPI)里<b>凭空多出一倍的条目</b>,用的人不知道该用哪条;</li>
 *   <li>两个路径指向同一个方法,但<b>文档里看不出哪个是正统的</b>;</li>
 *   <li>前端 / 别的调用方各挑一个,时间久了就分不清哪个是「在用的」那个。</li>
 * </ol>
 * 所以规矩是:<b>只留一个,并且在那个方法的注释里说清楚为什么是它</b>。
 *
 * <p>⚠️ <b>纯反射,不启 Spring 上下文</b>(本项目的单测约定:不起 Spring、不连 Cassandra、不烧 token)。
 * ⚠️ <b>要用 {@link AnnotatedElementUtils} 而不是原生反射</b>:
 *    {@code @PostMapping("/x")} 本身不是 {@code RequestMapping},
 *    路径写在它自己的 {@code value} 上、原生反射只能看到空的 meta 注解 ——
 *    用 Spring 的「合并注解」才拿得到真正的路径。
 *
 * <p>⚠️ <b>这个类以前是假绿的</b>:它扫的包写成了 {@code com.smartqa.service}(全仓不存在),
 * 一条 Controller 都扫不到,断言永远通过。改成本模块真实包名后才真的开始检查。
 */
class ControllerPathTests {

    /**
     * 扫描根包。<b>必须是真实存在的包</b> —— 写成不存在的包会让下面三条断言全部变成空转。
     */
    private static final String BASE_PACKAGE = "com.smartqa.chat";

    /**
     * 已批准「两个 Controller 类共用一个 domain」的白名单。
     *
     * <p>{@code /v1/chat} 由 {@code ChatClientController} 与 {@code ChatCompletionController} 共用
     * (见 {@code docs/api/API-UNIFICATION.md} §3.2 #13 / #19):两者的方法段完全错开
     * ({@code GET /generate}、{@code /generateStream}、{@code /tools}、{@code /chats/{chatId}}、
     * {@code POST /feedback} vs {@code POST /completions}),Spring 不会 ambiguous mapping。
     *
     * <p>新增条目必须先在契约文档里立项 —— 同一个 domain 归两个类就意味着
     * 「谁负责这个 domain」要靠读方法段才能看出来,很容易撞车。
     */
    private static final Map<String, Set<String>> SHARED_DOMAIN_ALLOWLIST = Map.of(
            "/v1/chat", Set.of("ChatClientController", "ChatCompletionController"));

    @Test
    @DisplayName("没有哪个接口挂着多个路径(一个接口只留一个路径)")
    void noControllerMapsMultiplePaths() throws Exception {
        List<String> offenders = new ArrayList<>();

        for (Class<?> clazz : controllerClasses()) {
            // 类上的 @RequestMapping 也算:它会给这个类里的每个接口都加一条前缀
            check(clazz.getAnnotation(RequestMapping.class), clazz.getSimpleName(), offenders);
            for (Method method : clazz.getDeclaredMethods()) {
                check(AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class),
                        clazz.getSimpleName() + "#" + method.getName(), offenders);
            }
        }

        assertTrue(offenders.isEmpty(),
                "这些接口挂了多个路径(一个接口只留一个路径,理由写在方法注释里):" + offenders);
    }

    @Test
    @DisplayName("同一个 domain 不允许跨两个 Controller 类(白名单除外)")
    void noDomainSharedAcrossControllerClasses() throws Exception {
        // domain → 声明它的 Controller 类名
        Map<String, Set<String>> byDomain = new TreeMap<>();
        // domain → 没有类级 @RequestMapping 的 Controller(它们的路径只在方法上,domain 无从谈起)
        List<String> noBase = new ArrayList<>();

        for (Class<?> clazz : controllerClasses()) {
            RequestMapping base = clazz.getAnnotation(RequestMapping.class);
            String basePath = firstPath(base);
            if (basePath == null) {
                noBase.add(clazz.getSimpleName());
                continue;
            }
            byDomain.computeIfAbsent(domainOf(basePath), k -> new LinkedHashSet<>())
                    .add(clazz.getSimpleName());
        }

        List<String> offenders = new ArrayList<>();
        byDomain.forEach((domain, classes) -> {
            if (classes.size() < 2) {
                return;
            }
            String key = "/v1/" + domain;
            if (SHARED_DOMAIN_ALLOWLIST.getOrDefault(key, Set.of()).equals(classes)) {
                return;
            }
            offenders.add(domain + " ← " + classes);
        });

        assertTrue(offenders.isEmpty(),
                "这些 domain 被多个 Controller 类同时声明(要么合并成一个类,要么在 "
                        + "docs/api/API-UNIFICATION.md 里立项后加进 SHARED_DOMAIN_ALLOWLIST):" + offenders);
        assertTrue(noBase.isEmpty(),
                "这些 Controller 没有类级 @RequestMapping,domain 无法静态判定(统一后应挂 /v1/<domain>):" + noBase);
    }

    /**
     * 同一个「HTTP 方法 + 完整路径」不许出现两次 —— 那会让 Spring 在启动时
     * 抛 ambiguous mapping,整个应用起不来。
     *
     * <p>这条是 {@link #noDomainSharedAcrossControllerClasses()} 的兜底:
     * 白名单里的两个类共用 domain 是安全的,<b>前提是方法段真的错开</b>,这条就是钉住那个前提。
     */
    @Test
    @DisplayName("同一个「HTTP 方法 + 完整路径」不许被两个接口同时占用")
    void noDuplicateFullPaths() throws Exception {
        // 「METHOD /full/path」→ 声明它的「类#方法」
        Map<String, List<String>> byFullPath = new LinkedHashMap<>();

        for (Class<?> clazz : controllerClasses()) {
            String base = firstPath(clazz.getAnnotation(RequestMapping.class));
            for (Method method : clazz.getDeclaredMethods()) {
                RequestMapping mapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
                if (mapping == null) {
                    continue;
                }
                for (String path : pathsOf(mapping)) {
                    String full = normalize(base) + normalize(path);
                    for (RequestMethod httpMethod : httpMethodsOf(mapping)) {
                        byFullPath.computeIfAbsent(httpMethod.name() + " " + full, k -> new ArrayList<>())
                                .add(clazz.getSimpleName() + "#" + method.getName());
                    }
                }
            }
        }

        List<String> offenders = new ArrayList<>();
        byFullPath.forEach((full, owners) -> {
            if (owners.size() > 1) {
                offenders.add(full + " ← " + owners);
            }
        });

        assertTrue(offenders.isEmpty(),
                "这些「HTTP 方法 + 路径」被多个接口同时占用(Spring 启动会抛 ambiguous mapping):" + offenders);
    }

    // ────────────────────────── 内部工具 ──────────────────────────

    /** 扫出本模块所有 @Controller / @RestController(默认过滤器关掉,免得把 @Component 也捞进来)。 */
    private static List<Class<?>> controllerClasses() throws ClassNotFoundException {
        ClassPathScanningCandidateComponentProvider scanner =
                new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Controller.class));

        List<Class<?>> classes = new ArrayList<>();
        for (BeanDefinition definition : scanner.findCandidateComponents(BASE_PACKAGE)) {
            classes.add(Class.forName(definition.getBeanClassName()));
        }
        // 排序只为了让失败信息稳定可读
        classes.sort((a, b) -> a.getName().compareTo(b.getName()));
        return classes;
    }

    private void check(RequestMapping mapping, String where, List<String> offenders) {
        if (mapping == null) {
            return;
        }
        String[] paths = pathsOf(mapping);
        if (paths.length > 1) {
            offenders.add(where + " → " + Arrays.toString(paths));
        }
    }

    private static String[] pathsOf(RequestMapping mapping) {
        return mapping.path().length > 0 ? mapping.path() : mapping.value();
    }

    private static String firstPath(RequestMapping mapping) {
        if (mapping == null) {
            return null;
        }
        String[] paths = pathsOf(mapping);
        return paths.length > 0 ? paths[0] : null;
    }

    /** 没指定 method 的映射等于「所有方法都收」—— 按全部展开,否则会漏掉它和具体 GET/POST 的撞车。 */
    private static List<RequestMethod> httpMethodsOf(RequestMapping mapping) {
        return mapping.method().length > 0 ? List.of(mapping.method()) : List.of(RequestMethod.values());
    }

    /** 去掉尾部斜杠,统一成 {@code /a/b} 或空串(根路径)。 */
    private static String normalize(String path) {
        if (path == null || path.isBlank() || "/".equals(path)) {
            return "";
        }
        String p = path.startsWith("/") ? path : "/" + path;
        return p.endsWith("/") ? p.substring(0, p.length() - 1) : p;
    }

    /**
     * 取 domain 段:跳过开头的版本段({@code v1} / {@code v13} …)后剩下的第一段。
     * {@code /v1/chat-models} → {@code chat-models};{@code /v13/artifact} → {@code artifact}。
     */
    private static String domainOf(String basePath) {
        String[] segments = normalize(basePath).split("/");
        List<String> parts = new ArrayList<>();
        for (String s : segments) {
            if (!s.isBlank()) {
                parts.add(s);
            }
        }
        if (parts.isEmpty()) {
            return "";
        }
        int i = parts.get(0).matches("v\\d+") ? 1 : 0;
        return i < parts.size() ? parts.get(i) : "";
    }
}
