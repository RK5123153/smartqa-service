package com.smartqa.knowledge.support;

import com.smartqa.common.auth.AuthContext;
import com.smartqa.common.auth.AuthPrincipal;
import com.smartqa.common.auth.AuthProperties;
import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 「必须登录」闸门的单测 —— <b>不起 Spring 上下文、不连数据库</b>。
 *
 * <p>⚠️ 这个测试守的是<b>安全底线</b>:一旦有人把拦截器改成「取不到就放行」,
 * 全模块的对外端点就变成无鉴权入口 —— 而这种改动在编译期和代码审阅里都很容易看漏。
 */
class AuthRequiredInterceptorTests {

    private final AuthRequiredInterceptor interceptor = new AuthRequiredInterceptor(new AuthProperties());

    @AfterEach
    void clearIdentity() {
        AuthContext.clear();
    }

    @Test
    @DisplayName("没有身份 → 抛 AUTH_REQUIRED(20090),不是放行")
    void anonymousIsRejected() {
        BizException e = assertThrows(BizException.class,
                () -> interceptor.preHandle(request("/v1/files/list"), new MockHttpServletResponse(), new Object()));

        assertEquals(ResponseCodeEnum.AUTH_REQUIRED.getErrorCode(), e.getErrorCode(),
                "没登录必须回 20090 AUTH_REQUIRED");
    }

    @Test
    @DisplayName("有身份 → 放行")
    void authenticatedPasses() {
        AuthContext.set(principal());

        assertTrue(interceptor.preHandle(request("/v1/files/list"), new MockHttpServletResponse(), new Object()));
    }

    @Test
    @DisplayName("公共配置里的免登录路径 → 无身份也放行(/actuator/**、/error、/internal/**)")
    void permittedPathsPassWithoutIdentity() {
        for (String path : new String[]{"/actuator/health", "/error", "/internal/retrieval/search"}) {
            assertTrue(interceptor.preHandle(request(path), new MockHttpServletResponse(), new Object()),
                    "免登录路径不该被拦:" + path);
        }
    }

    @Test
    @DisplayName("接口文档路径(/v3/api-docs 等)也在放行名单里 —— 名单读的是公共配置,不是我写死的")
    void swaggerPathsFollowCommonConfig() {
        // ⚠️ 模拟公共配置里的 permit-paths(含 be-auth 加的接口文档路径)
        AuthProperties properties = new AuthProperties();
        properties.setPermitPaths(java.util.List.of(
                "/v1/auth/login", "/actuator/**", "/internal/**", "/error",
                "/v3/api-docs", "/v3/api-docs/**", "/swagger-ui.html", "/swagger-ui/**"));
        AuthRequiredInterceptor withSwagger = new AuthRequiredInterceptor(properties);

        for (String path : new String[]{"/v3/api-docs", "/v3/api-docs/swagger-config",
                "/swagger-ui.html", "/swagger-ui/index.html"}) {
            assertTrue(withSwagger.preHandle(request(path), new MockHttpServletResponse(), new Object()),
                    "接口文档路径不该被拦:" + path);
        }
    }

    @Test
    @DisplayName("放过一次之后不会把身份留在线程上(身份是请求域的)")
    void noIdentityLeak() {
        AuthContext.set(principal());
        interceptor.preHandle(request("/v1/files/list"), new MockHttpServletResponse(), new Object());

        AuthContext.clear();
        assertThrows(BizException.class,
                () -> interceptor.preHandle(request("/v1/files/list"), new MockHttpServletResponse(), new Object()),
                "清掉身份之后必须重新被拦");
    }

    @Test
    @DisplayName("CORS 预检放行 —— 预检不带身份,而且预检链不经过 ApiExceptionHandler,拦了会冒成 500")
    void corsPreflightIsAllowed() {
        assertTrue(interceptor.preHandle(
                        preflightRequest("/v1/knowledge-bases/list", "GET"),
                        new MockHttpServletResponse(), new Object()),
                "真预检必须放行,否则浏览器只显示「跨域失败」");

        // 带 Authorization 请求头的预检(前端带 token 的接口预检长这样)
        MockHttpServletRequest withAuthHeader = preflightRequest("/v1/files/upload-chunk", "POST");
        withAuthHeader.addHeader("Access-Control-Request-Headers", "authorization");
        assertTrue(interceptor.preHandle(withAuthHeader, new MockHttpServletResponse(), new Object()),
                "带 authorization 请求头的预检同样要放行");
    }

    @Test
    @DisplayName("裸 OPTIONS 不是预检 —— 照样走闸门(没有身份 → 20090)")
    void bareOptionsStillGated() {
        // ⚠️ 不能用「method == OPTIONS 就放行」糊弄:那会让任何裸 OPTIONS 绕过闸门。
        // CorsUtils.isPreFlightRequest 要求 Origin + Access-Control-Request-Method 都在才算真预检。
        BizException e = assertThrows(BizException.class,
                () -> interceptor.preHandle(
                        optionsRequest("/v1/knowledge-bases/list"), new MockHttpServletResponse(), new Object()));

        assertEquals(ResponseCodeEnum.AUTH_REQUIRED.getErrorCode(), e.getErrorCode(),
                "裸 OPTIONS 必须回 20090 AUTH_REQUIRED");
    }

    @Test
    @DisplayName("只带 Origin 或只带 Access-Control-Request-Method 的 OPTIONS 不是预检 —— 仍走闸门")
    void halfBakedPreflightStillGated() {
        MockHttpServletRequest onlyOrigin = optionsRequest("/v1/knowledge-bases/list");
        onlyOrigin.addHeader("Origin", "http://localhost:5173");

        MockHttpServletRequest onlyRequestMethod = optionsRequest("/v1/knowledge-bases/list");
        onlyRequestMethod.addHeader("Access-Control-Request-Method", "GET");

        for (MockHttpServletRequest request : new MockHttpServletRequest[]{onlyOrigin, onlyRequestMethod}) {
            BizException e = assertThrows(BizException.class,
                    () -> interceptor.preHandle(request, new MockHttpServletResponse(), new Object()),
                    "半个头的 OPTIONS 不是真预检,必须走闸门");
            assertEquals(ResponseCodeEnum.AUTH_REQUIRED.getErrorCode(), e.getErrorCode());
        }
    }

    private static AuthPrincipal principal() {
        return new AuthPrincipal("100001", "tester", "测试员", "jti-1",
                java.time.Instant.now(), java.time.Instant.now().plusSeconds(3600), false);
    }

    private static MockHttpServletRequest request(String uri) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", uri);
        request.setRequestURI(uri);
        request.setContextPath("");
        return request;
    }

    /** 裸 OPTIONS —— 没有 Origin,也没有 Access-Control-Request-Method */
    private static MockHttpServletRequest optionsRequest(String uri) {
        MockHttpServletRequest request = new MockHttpServletRequest("OPTIONS", uri);
        request.setRequestURI(uri);
        request.setContextPath("");
        return request;
    }

    /** 真预检 —— Origin + Access-Control-Request-Method 两个头都在 */
    private static MockHttpServletRequest preflightRequest(String uri, String method) {
        MockHttpServletRequest request = optionsRequest(uri);
        request.addHeader("Origin", "http://localhost:5173");
        request.addHeader("Access-Control-Request-Method", method);
        return request;
    }
}
