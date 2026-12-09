package com.smartqa.catalog.support;

import com.smartqa.common.auth.AuthContext;
import com.smartqa.common.auth.AuthProperties;
import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 闸门对 CORS 预检的处理 —— <b>纯单测</b>，不连数据库、不起 Spring 上下文。
 *
 * <p>盯的是「预检不许被闸门拦」：浏览器发 OPTIONS 预检时**不会带 Authorization**，
 * 闸门若照常 {@code requireUserId()} 就抛 {@code BizException} —— 而
 * <b>预检链不经过 {@code ApiExceptionHandler}</b>，异常会冒成 500，
 * 浏览器只显示「跨域失败」，排查时根本看不出是鉴权问题。
 *
 * <p>⚠️ <b>这条单测只能钉住闸门的判断逻辑，钉不住「整条预检链」</b> ——
 * 单测直接调 {@code preHandle}，没有真实的 CORS 过滤器链。所以
 * 「CORS 预检不被拦」这条验收<b>必须真的发一个带 {@code Origin} +
 * {@code Access-Control-Request-Method} 的 OPTIONS 请求</b>去验，
 * 不能只看这个测试绿。
 */
class AuthRequiredInterceptorPreflightTests {

    private final AuthRequiredInterceptor interceptor =
            new AuthRequiredInterceptor(new AuthProperties());

    @AfterEach
    void clearContext() {
        AuthContext.clear();
    }

    /**
     * 造一个真正的 CORS 预检请求 —— {@code Origin} + {@code Access-Control-Request-Method} 都要有。
     */
    private MockHttpServletRequest preflight(String uri) {
        MockHttpServletRequest request = new MockHttpServletRequest("OPTIONS", uri);
        request.setRequestURI(uri);
        request.addHeader("Origin", "http://localhost:5173");
        request.addHeader("Access-Control-Request-Method", "POST");
        return request;
    }

    @Test
    @DisplayName("CORS 预检 → 放行（不带 Authorization 也不能拦）")
    void corsPreflightIsNotBlocked() {
        assertDoesNotThrow(
                () -> interceptor.preHandle(preflight("/v1/agents/list"), null, null),
                "预检必须放行 —— 拦掉就是 500，浏览器只显示「跨域失败」");
        assertDoesNotThrow(
                () -> interceptor.preHandle(preflight("/v1/engines/parser/list"), null, null));
    }

    @Test
    @DisplayName("裸 OPTIONS（没有 Origin / Access-Control-Request-Method）不是预检，仍走闸门")
    void bareOptionsStillGoesThroughGate() {
        MockHttpServletRequest request = new MockHttpServletRequest("OPTIONS", "/v1/agents/list");
        request.setRequestURI("/v1/agents/list");

        BizException error = assertThrows(BizException.class,
                () -> interceptor.preHandle(request, null, null));
        assertEquals(ResponseCodeEnum.AUTH_REQUIRED.getErrorCode(), error.getErrorCode(),
                "裸 OPTIONS 不是预检,必须照常走闸门");
    }

    @Test
    @DisplayName("普通业务端点没身份仍然被拒 —— 放行预检不能放宽业务闸门")
    void businessEndpointWithoutIdentityIsStillRejected() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/v1/agents/list");
        request.setRequestURI("/v1/agents/list");

        BizException error = assertThrows(BizException.class,
                () -> interceptor.preHandle(request, null, null));
        assertEquals(ResponseCodeEnum.AUTH_REQUIRED.getErrorCode(), error.getErrorCode());
    }
}
