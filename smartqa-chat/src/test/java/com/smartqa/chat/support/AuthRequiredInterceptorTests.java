package com.smartqa.chat.support;

import com.smartqa.common.auth.AuthContext;
import com.smartqa.common.auth.AuthPrincipal;
import com.smartqa.common.auth.AuthProperties;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * {@link AuthRequiredInterceptor} 的闸门行为 —— 纯单测,不启 Spring、不连库。
 *
 * <p>⚠️ <b>为什么专门测预检</b>:T24 实测发现预检被打成 <b>500</b> ——
 * 预检走 {@code FrameworkServlet.doOptions} 那条链,拦截器抛的 {@code BizException}
 * <b>没被 {@code ApiExceptionHandler} 接住</b>,直接冒成 500;浏览器只显示「跨域失败」,
 * 看不出是鉴权问题。而当时 192 条单测全绿 —— <b>因为没有一条测预检</b>。
 * 这条钉住它:预检必须放行,裸 OPTIONS 必须照常走闸门。
 */
class AuthRequiredInterceptorTests {

    private static AuthRequiredInterceptor interceptor() {
        AuthProperties props = new AuthProperties();
        props.setPermitPaths(List.of("/v1/auth/login", "/actuator/**", "/internal/**", "/error"));
        return new AuthRequiredInterceptor(props);
    }

    private static HttpServletRequest request(String method, String uri, String origin, String acrm) {
        HttpServletRequest req = mock(HttpServletRequest.class);
        when(req.getMethod()).thenReturn(method);
        when(req.getRequestURI()).thenReturn(uri);
        when(req.getContextPath()).thenReturn("");
        when(req.getHeader("Origin")).thenReturn(origin);
        when(req.getHeader("Access-Control-Request-Method")).thenReturn(acrm);
        return req;
    }

    // ────────────────────────── 预检必须放行 ──────────────────────────

    @Test
    @DisplayName("CORS 预检(Origin + Access-Control-Request-Method)→ 放行,不能抛「请先登录」")
    void preFlightRequestIsLetThrough() {
        HttpServletRequest req = request("OPTIONS", "/v1/chat/completions",
                "http://localhost:5173", "POST");

        // 没登录也必须放行:预检不带业务身份,且响应头由 PreFlightHandler 在拦截器之后写
        assertDoesNotThrow(() -> interceptor().preHandle(req, mock(HttpServletResponse.class), new Object()),
                "预检被打成 500 → 浏览器只显示「跨域失败」,该模块所有接口在直连网关时全部不可用");
    }

    @Test
    @DisplayName("预检放行即使路径不在 permit-paths 里(预检本来就不该查名单)")
    void preFlightIsNotSubjectToPermitList() {
        HttpServletRequest req = request("OPTIONS", "/v1/structured-outputs/book-info",
                "https://example.com", "GET");

        assertDoesNotThrow(() -> interceptor().preHandle(req, mock(HttpServletResponse.class), new Object()));
    }

    // ────────────────────────── 裸 OPTIONS 照常走闸门 ──────────────────────────

    /**
     * ⚠️ <b>这条是 {@code CorsUtils.isPreFlightRequest} 与 {@code method.equals("OPTIONS")} 的区别</b>:
     * 只有 {@code Origin} + {@code Access-Control-Request-Method} 都在才是真预检。
     * 裸 OPTIONS 不是预检,必须照常要身份 —— 否则留一个不鉴权的口子。
     */
    @Test
    @DisplayName("裸 OPTIONS(没有 Access-Control-Request-Method)→ 不是预检,照常走闸门")
    void bareOptionsRequestStillRequiresIdentity() {
        HttpServletRequest req = request("OPTIONS", "/v1/chat/completions",
                "http://localhost:5173", null);

        assertThrows(RuntimeException.class,
                () -> interceptor().preHandle(req, mock(HttpServletResponse.class), new Object()),
                "裸 OPTIONS 不能被当成预检放行 —— 那等于留一个不鉴权的入口");
    }

    // ────────────────────────── 正常业务请求 ──────────────────────────

    @Test
    @DisplayName("没登录的普通 POST → 抛「请先登录」(由 ApiExceptionHandler 转成 401/20090)")
    void anonymousBusinessRequestIsRejected() {
        HttpServletRequest req = request("POST", "/v1/chat/completions", null, null);

        assertThrows(RuntimeException.class,
                () -> interceptor().preHandle(req, mock(HttpServletResponse.class), new Object()));
    }

    @Test
    @DisplayName("permit-paths 里的路径(/internal/**)→ 放行,服务间调用不带用户 token")
    void permittedPathIsLetThrough() {
        HttpServletRequest req = request("POST", "/internal/memory/turn", null, null);

        assertDoesNotThrow(() -> interceptor().preHandle(req, mock(HttpServletResponse.class), new Object()));
    }

    @Test
    @DisplayName("带 context path 时要先剥掉再比(部署在子路径下 /internal/** 不会被误拦)")
    void contextPathIsStrippedBeforeMatching() {
        HttpServletRequest req = mock(HttpServletRequest.class);
        when(req.getMethod()).thenReturn("POST");
        when(req.getRequestURI()).thenReturn("/smartqa/internal/memory/turn");
        when(req.getContextPath()).thenReturn("/smartqa");
        when(req.getHeader("Origin")).thenReturn(null);
        when(req.getHeader("Access-Control-Request-Method")).thenReturn(null);

        assertDoesNotThrow(() -> interceptor().preHandle(req, mock(HttpServletResponse.class), new Object()),
                "不剥 context path 的话,子路径部署时服务间调用会被误拦成 401");
    }

    @Test
    @DisplayName("已登录的普通请求 → 放行")
    void authenticatedRequestIsLetThrough() {
        HttpServletRequest req = request("POST", "/v1/chat/completions", null, null);
        AuthPrincipal principal = new AuthPrincipal("u_01daf2b30b24", "someone", "某人",
                "jti-1", Instant.now(), Instant.now().plusSeconds(3600), false);

        AuthContext.runWith(principal, () -> assertDoesNotThrow(
                () -> interceptor().preHandle(req, mock(HttpServletResponse.class), new Object())));
    }
}
