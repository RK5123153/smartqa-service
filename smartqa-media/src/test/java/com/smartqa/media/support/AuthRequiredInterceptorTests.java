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
        for (String path : new String[]{"/actuator/health", "/error"}) {
            assertTrue(interceptor.preHandle(request(path), new MockHttpServletResponse(), new Object()),
                    "免登录路径不该被拦:" + path);
        }
    }

    private static MockHttpServletRequest request(String uri) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", uri);
        request.setRequestURI(uri);
        request.setContextPath("");
        return request;
    }
}
