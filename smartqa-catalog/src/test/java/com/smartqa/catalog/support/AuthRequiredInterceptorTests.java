package com.smartqa.catalog.support;

import com.smartqa.common.auth.AuthContext;
import com.smartqa.common.auth.AuthPrincipal;
import com.smartqa.common.auth.AuthProperties;
import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 身份闸门测试 —— <b>不连数据库</b>，不起 Spring 上下文。
 *
 * <p>盯三件事：
 * <ol>
 *   <li><b>业务端点没身份就进不去</b>（无 token → 401/20090），而且<b>与 shadow 模式无关</b>
 *       —— 闸门是业务层的兜底，不看模式；</li>
 *   <li><b>{@code /internal/**} 仍然放行</b> —— 服务间内部调用不带用户 token，
 *       它靠网关 403 挡在公网外；</li>
 *   <li>有身份就放行。</li>
 * </ol>
 */
class AuthRequiredInterceptorTests {

    private final AuthRequiredInterceptor interceptor =
            new AuthRequiredInterceptor(new AuthProperties());

    @AfterEach
    void clearContext() {
        AuthContext.clear();
    }

    private MockHttpServletRequest request(String uri) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", uri);
        request.setRequestURI(uri);
        return request;
    }

    private static AuthPrincipal principal() {
        return new AuthPrincipal("u_test", "tester", "测试用户", "jti-1",
                Instant.now(), Instant.now().plusSeconds(3600), false);
    }

    @Test
    @DisplayName("业务端点没有身份 → AUTH_REQUIRED(20090)")
    void businessEndpointWithoutIdentityIsRejected() {
        BizException error = assertThrows(BizException.class,
                () -> interceptor.preHandle(request("/v1/engines/parser/list"), null, null));
        assertEquals(ResponseCodeEnum.AUTH_REQUIRED.getErrorCode(), error.getErrorCode(),
                "没身份必须报 AUTH_REQUIRED");
    }

    @Test
    @DisplayName("有身份 → 放行")
    void businessEndpointWithIdentityPasses() {
        AuthContext.set(principal());
        assertDoesNotThrow(
                () -> interceptor.preHandle(request("/v1/engines/parser/list"), null, null));
    }

    @Test
    @DisplayName("/internal/** 仍然放行 —— 服务间调用不带用户 token")
    void internalPathStaysOpen() {
        assertDoesNotThrow(
                () -> interceptor.preHandle(request("/internal/catalog/models"), null, null));
        assertDoesNotThrow(
                () -> interceptor.preHandle(request("/internal/catalog/agents/1"), null, null));
    }

    @Test
    @DisplayName("actuator 与登录接口放行")
    void actuatorAndLoginStayOpen() {
        assertDoesNotThrow(
                () -> interceptor.preHandle(request("/actuator/health"), null, null));
        assertDoesNotThrow(
                () -> interceptor.preHandle(request("/v1/auth/login"), null, null));
    }

    @Test
    @DisplayName("context path 前缀要剥掉再比对（部署在子路径下也要能放行）")
    void contextPathIsStrippedBeforeMatching() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/catalog/internal/catalog/models");
        request.setRequestURI("/catalog/internal/catalog/models");
        request.setContextPath("/catalog");
        assertDoesNotThrow(() -> interceptor.preHandle(request, (HttpServletResponse) null, null),
                "带 context path 时内部接口仍应放行");
    }
}
