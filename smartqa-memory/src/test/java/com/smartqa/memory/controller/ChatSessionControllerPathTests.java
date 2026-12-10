package com.smartqa.memory.controller;

import com.smartqa.common.utils.CursorResponse;
import com.smartqa.common.utils.Response;
import com.smartqa.memory.model.vo.chat.ChatMessagePageRspVO;
import com.smartqa.memory.model.vo.chat.DeleteChatReqVO;
import com.smartqa.memory.model.vo.chat.DeleteChatRspVO;
import com.smartqa.memory.model.vo.chat.FindChatHistoryMessageReqVO;
import com.smartqa.memory.model.vo.chat.FindChatHistoryMessageRspVO;
import com.smartqa.memory.model.vo.chat.FindChatListReqVO;
import com.smartqa.memory.model.vo.chat.FindChatListRspVO;
import com.smartqa.memory.model.vo.chat.NewChatReqVO;
import com.smartqa.memory.model.vo.chat.NewChatRspVO;
import com.smartqa.memory.model.vo.chat.RenameChatReqVO;
import com.smartqa.memory.model.vo.chat.RenameChatRspVO;
import com.smartqa.memory.model.vo.chat.RollbackTurnRspVO;
import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.server.PathContainer;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 会话端点的路径映射测试 —— <b>纯反射</b>,不连数据库、不起 Spring 上下文。
 *
 * <p>盯三件事:
 * <ol>
 *   <li><b>搬路径时有没有少搬一个 / 拼错一个</b> —— 编译期发现不了,少搬一个要到运行时 404 才暴露;</li>
 *   <li><b>{@code {uuid}} 有没有被约束成 UUID 格式</b> —— 不约束的话 {@code GET /v1/chats/list}
 *       会被当成 uuid 去查会话,然后 404(§7.2 那个坑);</li>
 *   <li><b>入参/出参形状有没有变</b> —— 前端已经按现在的形状接完了,形状一变就白接。</li>
 * </ol>
 *
 * <p>契约见 {@code docs/api/API-UNIFICATION.md} §3.3。
 */
class ChatSessionControllerPathTests {

    /** 期望的会话端点全集 —— 8 条,方法段与旧路径逐字对应 */
    private static final Set<String> EXPECTED_CHATS = new LinkedHashSet<>(Set.of(
            "POST /v1/chats/new",
            "POST /v1/chats/list",
            "POST /v1/chats/delete",
            "POST /v1/chats/message/list",
            "POST /v1/chats/summary/rename",
            "DELETE /v1/chats/{uuid}/last-turn",
            "GET /v1/chats/{uuid}",
            "DELETE /v1/chats/{uuid}"));

    /** 运维端点 —— 网关 403,直连 memory 8085 用 */
    private static final Set<String> EXPECTED_ADMINS = new LinkedHashSet<>(Set.of(
            "GET /v1/admins/chats",
            "DELETE /v1/admins/chats",
            "DELETE /v1/admins/chats/{chatId}",
            "GET /v1/admins/chats/{chatId}/memory",
            "POST /v1/admins/chats/migrate-from-files"));

    /** 内部接口 —— 路径不变 */
    private static final Set<String> EXPECTED_INTERNAL = new LinkedHashSet<>(Set.of(
            "POST /internal/memory/turn",
            "GET /internal/memory/{chatId}/history"));

    // ──────────── 端点扫描 ────────────

    /** 扫出控制器里实际注册的「HTTP 方法 + 完整路径」,路径变量只留变量名(去掉正则) */
    private static Set<String> actualEndpoints(Class<?> controller) {
        RequestMapping classMapping = controller.getAnnotation(RequestMapping.class);
        assertNotNull(classMapping, controller.getSimpleName() + " 必须有类级 @RequestMapping");
        assertEquals(1, classMapping.value().length, controller.getSimpleName() + " 的类级 base 只应有一个");
        String base = classMapping.value()[0];

        Set<String> found = new LinkedHashSet<>();
        for (Method method : controller.getDeclaredMethods()) {
            for (String path : pathsOf(method, PostMapping.class)) {
                found.add("POST " + join(base, path));
            }
            for (String path : pathsOf(method, GetMapping.class)) {
                found.add("GET " + join(base, path));
            }
            for (String path : pathsOf(method, DeleteMapping.class)) {
                found.add("DELETE " + join(base, path));
            }
        }
        return found;
    }

    private static <A extends java.lang.annotation.Annotation> List<String> pathsOf(
            Method method, Class<A> annotationType) {
        A annotation = method.getAnnotation(annotationType);
        if (annotation == null) {
            return List.of();
        }
        String[] raw;
        try {
            raw = (String[]) annotationType.getMethod("value").invoke(annotation);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("读不了 " + annotationType.getSimpleName(), e);
        }
        List<String> out = new java.util.ArrayList<>(raw.length);
        for (String path : raw) {
            out.add(stripRegex(path));
        }
        return out;
    }

    /** {@code /{uuid:xxx}} → {@code /{uuid}}(正则部分只在匹配时才有意义,列端点时去掉) */
    private static String stripRegex(String path) {
        StringBuilder sb = new StringBuilder();
        int i = 0;
        while (i < path.length()) {
            char c = path.charAt(i);
            if (c != '{') {
                sb.append(c);
                i++;
                continue;
            }
            // ⚠️ 正则里自带花括号({8}、{12})—— 找闭合括号必须数深度,不能 indexOf('}')
            int close = matchingBrace(path, i);
            if (close < 0) {
                sb.append(path.substring(i));
                break;
            }
            int colon = path.indexOf(':', i);
            if (colon > i && colon < close) {
                sb.append(path, i, colon).append('}');
            } else {
                sb.append(path, i, close + 1);
            }
            i = close + 1;
        }
        return sb.toString();
    }

    private static int matchingBrace(String path, int open) {
        int depth = 0;
        for (int j = open; j < path.length(); j++) {
            char c = path.charAt(j);
            if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0) {
                    return j;
                }
            }
        }
        return -1;
    }

    private static String join(String base, String path) {
        if (path == null || path.isEmpty()) {
            return base;
        }
        return base.endsWith("/") ? base.substring(0, base.length() - 1) + path : base + path;
    }

    // ──────────── 端点全集 ────────────

    @Test
    @DisplayName("会话端点全部挂在 /v1/chats 下,8 条一个不多一个不少")
    void sessionEndpointsMovedToV1Chats() {
        Set<String> actual = actualEndpoints(ChatSessionController.class);

        Set<String> missing = new TreeSet<>(EXPECTED_CHATS);
        missing.removeAll(actual);
        assertTrue(missing.isEmpty(), "漏搬的端点:" + missing);

        Set<String> extra = new TreeSet<>(actual);
        extra.removeAll(EXPECTED_CHATS);
        assertTrue(extra.isEmpty(), "多出来的端点:" + extra);

        assertEquals(EXPECTED_CHATS.size(), actual.size(), "会话端点总数必须是 8");
    }

    @Test
    @DisplayName("运维端点挂在 /v1/admins,内部端点仍是 /internal/memory")
    void adminAndInternalEndpoints() {
        assertEquals(EXPECTED_ADMINS, actualEndpoints(AdminController.class));
        assertEquals(EXPECTED_INTERNAL, actualEndpoints(InternalMemoryController.class));
    }

    @Test
    @DisplayName("旧路径 /chat/** 、/v13/chats/** 、/admin/** 不再注册")
    void oldPathsAreGone() {
        for (Class<?> controller : List.of(ChatSessionController.class, AdminController.class,
                InternalMemoryController.class)) {
            RequestMapping classMapping = controller.getAnnotation(RequestMapping.class);
            String base = classMapping.value()[0];
            assertFalse(base.startsWith("/chat"), controller.getSimpleName() + " 还挂在旧 base:" + base);
            assertFalse(base.startsWith("/v13"), controller.getSimpleName() + " 还挂在旧 base:" + base);
            assertFalse(base.startsWith("/admin"), controller.getSimpleName() + " 还挂在旧 base:" + base);

            for (String endpoint : actualEndpoints(controller)) {
                assertFalse(endpoint.contains("/v13/"), "还挂着旧前缀:" + endpoint);
                assertFalse(endpoint.contains("/chat/"), "还挂着旧前缀:" + endpoint);
                assertFalse(endpoint.contains("/admin/"), "还挂着旧前缀:" + endpoint);
            }
        }
    }

    // ──────────── {uuid} 不能吃掉字面量路径 ────────────

    @Test
    @DisplayName("GET /v1/chats/list 这类字面量路径不会被 {uuid} 吃掉")
    void uuidVariableIsConstrainedToUuidFormat() throws Exception {
        PathPattern getByUuid = PathPatternParser.defaultInstance.parse(fullGetPath("chatHistory"));
        PathPattern deleteByUuid = PathPatternParser.defaultInstance.parse(fullDeletePath("softDeleteChat"));

        for (String literal : List.of("/v1/chats/list", "/v1/chats/new", "/v1/chats/delete",
                "/v1/chats/completion", "/v1/chats/summary", "/v1/chats/message/list")) {
            PathContainer candidate = PathContainer.parsePath(literal);
            assertFalse(getByUuid.matches(candidate), "GET {uuid} 吃掉了字面量路径:" + literal);
            assertFalse(deleteByUuid.matches(candidate), "DELETE {uuid} 吃掉了字面量路径:" + literal);
        }

        PathContainer real = PathContainer.parsePath("/v1/chats/1c17f7cb-9c9c-4c00-a4b5-0877c1ffef75");
        assertTrue(getByUuid.matches(real), "合法 UUID 反而不该被匹配上");
        assertTrue(deleteByUuid.matches(real), "合法 UUID 反而不该被匹配上");
    }

    /** 从注解里读<b>带正则</b>的原始路径 —— 正则被去掉了就说明约束没了,测试要失败 */
    private static String rawGetPath(String methodName) throws Exception {
        return ChatSessionController.class.getDeclaredMethod(methodName, String.class)
                .getAnnotation(GetMapping.class).value()[0];
    }

    private static String rawDeletePath(String methodName) throws Exception {
        return ChatSessionController.class.getDeclaredMethod(methodName, String.class)
                .getAnnotation(DeleteMapping.class).value()[0];
    }

    /** 类级 base + 方法级路径 —— 匹配要按完整路径算,只看方法级就测不出「吃掉字面量路径」 */
    private static String fullGetPath(String methodName) throws Exception {
        return basePath() + rawGetPath(methodName);
    }

    private static String fullDeletePath(String methodName) throws Exception {
        return basePath() + rawDeletePath(methodName);
    }

    private static String basePath() {
        return ChatSessionController.class.getAnnotation(RequestMapping.class).value()[0];
    }

    @Test
    @DisplayName("{uuid} 的取值约束是 UUID 格式(不是放任任何字符串)")
    void uuidVariableCarriesUuidRegex() throws Exception {
        String expected = "/{uuid:[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}"
                + "-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}}";
        assertEquals(expected, rawGetPath("chatHistory"), "GET 的 {uuid} 约束不对");
        assertEquals(expected, rawDeletePath("softDeleteChat"), "DELETE 的 {uuid} 约束不对");
    }

    // ──────────── 入参 / 出参形状 ────────────

    @Test
    @DisplayName("8 个端点的入参/出参形状一个都没变")
    void requestAndResponseShapesUnchanged() throws Exception {
        assertEquals(Response.class, returnTypeOf("newChat"));
        assertEquals(Response.class, returnTypeOf("deleteChat"));
        assertEquals(Response.class, returnTypeOf("renameChatSummary"));
        assertEquals(Response.class, returnTypeOf("rollbackLastTurn"));
        assertEquals(Response.class, returnTypeOf("chatHistory"));
        assertEquals(Response.class, returnTypeOf("softDeleteChat"));
        assertEquals(CursorResponse.class, returnTypeOf("findChatList"));
        assertEquals(ChatMessagePageRspVO.class, returnTypeOf("findChatHistoryMessages"));

        assertEquals(NewChatRspVO.class, genericArgumentOf("newChat", 0));
        assertEquals(DeleteChatRspVO.class, genericArgumentOf("deleteChat", 0));
        assertEquals(RenameChatRspVO.class, genericArgumentOf("renameChatSummary", 0));
        assertEquals(RollbackTurnRspVO.class, genericArgumentOf("rollbackLastTurn", 0));
        assertEquals(FindChatListRspVO.class, genericArgumentOf("findChatList", 0));

        // chatHistory 的出参是 Response<List<FindChatHistoryMessageRspVO>> —— 元素类型也要钉住
        Type historyArg = genericArgumentOf("chatHistory", 0);
        assertEquals(List.class, rawClassOf(historyArg));
        assertEquals(FindChatHistoryMessageRspVO.class,
                ((ParameterizedType) historyArg).getActualTypeArguments()[0]);
        assertEquals(Map.class, rawClassOf(genericArgumentOf("softDeleteChat", 0)));

        // 入参:只有 list 的请求体可以整个省略,其余必填 —— 少一个 @Valid / 改一个 required 都是契约变更
        assertEquals(FindChatListReqVO.class, bodyTypeOf("findChatList"));
        assertFalse(bodyRequired("findChatList"), "list 的请求体必须仍然是可选的");
        assertEquals(NewChatReqVO.class, bodyTypeOf("newChat"));
        assertEquals(DeleteChatReqVO.class, bodyTypeOf("deleteChat"));
        assertEquals(RenameChatReqVO.class, bodyTypeOf("renameChatSummary"));
        assertEquals(FindChatHistoryMessageReqVO.class, bodyTypeOf("findChatHistoryMessages"));
        assertTrue(bodyRequired("newChat"));
        assertTrue(bodyRequired("deleteChat"));
        assertTrue(bodyRequired("renameChatSummary"));
        assertTrue(bodyRequired("findChatHistoryMessages"));
    }

    private static Method method(String name, Class<?>... params) throws Exception {
        return ChatSessionController.class.getDeclaredMethod(name, params);
    }

    private static Class<?> returnTypeOf(String name) throws Exception {
        return method(name, bodyParamOf(name)).getReturnType();
    }

    private static Type genericArgumentOf(String name, int index) throws Exception {
        Type type = method(name, bodyParamOf(name)).getGenericReturnType();
        assertTrue(type instanceof ParameterizedType, name + " 的返回类型不是参数化的");
        return ((ParameterizedType) type).getActualTypeArguments()[index];
    }

    /** 取参数化类型的裸类({@code List<X>} → {@code List}) */
    private static Class<?> rawClassOf(Type type) {
        if (type instanceof Class<?> clazz) {
            return clazz;
        }
        if (type instanceof ParameterizedType parameterized) {
            return (Class<?>) parameterized.getRawType();
        }
        throw new IllegalStateException("不是类:" + type);
    }

    private static Class<?> bodyParamOf(String name) {
        return switch (name) {
            case "newChat" -> NewChatReqVO.class;
            case "findChatList" -> FindChatListReqVO.class;
            case "deleteChat" -> DeleteChatReqVO.class;
            case "findChatHistoryMessages" -> FindChatHistoryMessageReqVO.class;
            case "renameChatSummary" -> RenameChatReqVO.class;
            default -> String.class;
        };
    }

    private static Class<?> bodyTypeOf(String name) throws Exception {
        return method(name, bodyParamOf(name)).getParameters()[0].getType();
    }

    private static boolean bodyRequired(String name) throws Exception {
        RequestBody body = method(name, bodyParamOf(name)).getParameters()[0].getAnnotation(RequestBody.class);
        assertNotNull(body, name + " 的入参上必须有 @RequestBody");
        return body.required();
    }
}
