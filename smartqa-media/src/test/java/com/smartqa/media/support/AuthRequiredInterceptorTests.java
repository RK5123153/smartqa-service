package com.smartqa.media.support;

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

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 「必须登录」闸门的单测 —— <b>不起 Spring 上下文、不连数据库</b>。
 *
 * <p>⚠️ 媒体模块<b>每一个端点都要花钱</b>(调 MiniMax 计费),所以这一层不只是「权限」,
 * 还是「别让匿名请求把额度烧掉」。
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
                () -> interceptor.preHandle(request("/v1/speeches"), new MockHttpServletResponse(), new Object()));

        assertEquals(ResponseCodeEnum.AUTH_REQUIRED.getErrorCode(), e.getErrorCode(),
                "没登录必须回 20090 AUTH_REQUIRED");
    }

    @Test
    @DisplayName("有身份 → 放行")
    void authenticatedPasses() {
        AuthContext.set(new AuthPrincipal("100001", "tester", "测试员", "jti-1",
                Instant.now(), Instant.now().plusSeconds(3600), false));

        assertTrue(interceptor.preHandle(request("/v1/speeches"), new MockHttpServletResponse(), new Object()));
    }

    @Test
    @DisplayName("公共配置里的免登录路径 → 无身份也放行")
    void permittedPathsPassWithoutIdentity() {
        for (String path : new String[]{"/actuator/health", "/error", "/internal/media/xxx"}) {
            assertTrue(interceptor.preHandle(request(path), new MockHttpServletResponse(), new Object()),
                    "免登录路径不该被拦:" + path);
        }
    }

    @Test
    @DisplayName("部署在子路径下:先剥 context path 再比 —— /internal/** 不会被误拦")
    void contextPathIsStrippedBeforeMatching() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/app/internal/media/xxx");
        request.setRequestURI("/app/internal/media/xxx");
        request.setContextPath("/app");

        assertTrue(interceptor.preHandle(request, new MockHttpServletResponse(), new Object()),
                "带 context path 的 /internal/** 必须放行(不剥前缀会把它当业务路径拦掉)");
    }

    @Test
    @DisplayName("CORS 预检放行 —— 预检不带身份,而且预检链不经过 ApiExceptionHandler,拦了会冒成 500")
    void corsPreflightIsAllowed() {
        assertTrue(interceptor.preHandle(
                        preflightRequest("/v1/images/text2img", "POST"),
                        new MockHttpServletResponse(), new Object()),
                "真预检必须放行,否则浏览器只显示「跨域失败」");

        // 带 Authorization 请求头的预检(前端带 token 的接口预检长这样)
        MockHttpServletRequest withAuthHeader = preflightRequest("/v1/speeches", "POST");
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
                        optionsRequest("/v1/images/text2img"), new MockHttpServletResponse(), new Object()));

        assertEquals(ResponseCodeEnum.AUTH_REQUIRED.getErrorCode(), e.getErrorCode(),
                "裸 OPTIONS 必须回 20090 AUTH_REQUIRED");
    }

    @Test
    @DisplayName("只带 Origin 或只带 Access-Control-Request-Method 的 OPTIONS 不是预检 —— 仍走闸门")
    void halfBakedPreflightStillGated() {
        MockHttpServletRequest onlyOrigin = optionsRequest("/v1/images/text2img");
        onlyOrigin.addHeader("Origin", "http://localhost:5173");

        MockHttpServletRequest onlyRequestMethod = optionsRequest("/v1/images/text2img");
        onlyRequestMethod.addHeader("Access-Control-Request-Method", "POST");

        for (MockHttpServletRequest request : new MockHttpServletRequest[]{onlyOrigin, onlyRequestMethod}) {
            BizException e = assertThrows(BizException.class,
                    () -> interceptor.preHandle(request, new MockHttpServletResponse(), new Object()),
                    "半个头的 OPTIONS 不是真预检,必须走闸门");
            assertEquals(ResponseCodeEnum.AUTH_REQUIRED.getErrorCode(), e.getErrorCode());
        }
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
