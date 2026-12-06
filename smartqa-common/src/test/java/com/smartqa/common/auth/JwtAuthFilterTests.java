package com.smartqa.common.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link JwtAuthFilter} 的单元测试 —— 不起 Spring 上下文,用 {@code MockHttpServletRequest}。
 *
 * <p>把两种模式的行为钉死:
 * <ul>
 *   <li><b>shadow</b>:带不带 token 都放行(迁移期不能把线上打成 401),带了就填上下文;</li>
 *   <li><b>enforced</b>:缺 token / 无效 / 已吊销 → 401;初始密码没改 → 403;放行名单照放。</li>
 * </ul>
 * 另外钉死「请求结束后上下文必须清空」—— 不清就是跨请求身份串味(最典型的越权)。
 */
class JwtAuthFilterTests {

    private static final String SECRET = "test-secret-for-unit-tests-0123456789abcdef";

    /** 记录链有没有被调用 + 链里看到的身份 */
    private static final class RecordingChain implements FilterChain {
        private final AtomicBoolean called = new AtomicBoolean(false);
        private final AtomicReference<String> userIdInChain = new AtomicReference<>();

        @Override
        public void doFilter(jakarta.servlet.ServletRequest request, jakarta.servlet.ServletResponse response) {
            called.set(true);
            userIdInChain.set(AuthContext.currentUserId());
        }
    }

    /** 吊销存储的桩:默认什么都不吊销 */
    private static final class StubRevocationStore implements TokenRevocationStore {
        private boolean revoked;
        private boolean unavailable;

        @Override
        public void revokeToken(String jti, Instant expiresAt) {
            // 测试里不写
        }

        @Override
        public void revokeAllForUser(String userId, Instant issuedBefore, Duration ttl) {
            // 测试里不写
        }

        @Override
        public boolean isRevoked(AuthPrincipal principal) {
            if (unavailable) {
                // enforced 模式下存储不可用:必须拒绝,不能「当作没吊销」
                throw new TokenRevocationUnavailableException("Redis 不可用(测试)");
            }
            return revoked;
        }
    }

    private final StubRevocationStore revocationStore = new StubRevocationStore();

    @AfterEach
    void clearContext() {
        AuthContext.clear();
    }

    private static AuthProperties properties(AuthMode mode) {
        AuthProperties properties = new AuthProperties();
        properties.setMode(mode);
        properties.getJwt().setSecret(SECRET);
        properties.getJwt().setTtl(Duration.ofHours(12));
        return properties;
    }

    private JwtAuthFilter filter(AuthMode mode) {
        AuthProperties properties = properties(mode);
        return new JwtAuthFilter(properties, new JwtTokenProvider(properties), revocationStore);
    }

    private static MockHttpServletRequest request(String method, String uri, String token) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        if (token != null) {
            request.addHeader(JwtAuthFilter.AUTHORIZATION_HEADER, "Bearer " + token);
        }
        return request;
    }

    private static String issueToken(boolean mustChangePassword) {
        AuthProperties properties = properties(AuthMode.SHADOW);
        return new JwtTokenProvider(properties)
                .issue("u_1", "user1", "用户一", mustChangePassword).token();
    }

    private static void run(JwtAuthFilter filter, MockHttpServletRequest request,
                            MockHttpServletResponse response, RecordingChain chain)
            throws ServletException, IOException {
        filter.doFilter(request, response, chain);
    }

    // ──────────── shadow ────────────

    @Test
    @DisplayName("shadow:没带 token → 放行,上下文为空(迁移期不能打成 401)")
    void shadowWithoutToken() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        RecordingChain chain = new RecordingChain();

        run(filter(AuthMode.SHADOW), request("GET", "/v13/agent/list", null), response, chain);

        assertTrue(chain.called.get());
        assertNull(chain.userIdInChain.get());
        assertEquals(200, response.getStatus());
    }

    @Test
    @DisplayName("shadow:带了有效 token → 上下文填好,请求结束后清空")
    void shadowWithValidToken() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        RecordingChain chain = new RecordingChain();

        run(filter(AuthMode.SHADOW), request("GET", "/v13/agent/list", issueToken(false)), response, chain);

        assertTrue(chain.called.get());
        assertEquals("u_1", chain.userIdInChain.get());
        assertNull(AuthContext.currentUserId(), "请求结束后必须清空,否则下一个请求会带着这个身份");
    }

    @Test
    @DisplayName("shadow:token 是坏的 → 照样放行(只解析不拦)")
    void shadowWithBadToken() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        RecordingChain chain = new RecordingChain();

        run(filter(AuthMode.SHADOW), request("GET", "/v13/agent/list", "not-a-jwt"), response, chain);

        assertTrue(chain.called.get());
        assertNull(chain.userIdInChain.get());
        assertEquals(200, response.getStatus());
    }

    // ──────────── enforced ────────────

    @Test
    @DisplayName("enforced:没带 token → 401 + 20090,链不被调用")
    void enforcedWithoutToken() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        RecordingChain chain = new RecordingChain();

        run(filter(AuthMode.ENFORCED), request("GET", "/v13/agent/list", null), response, chain);

        assertFalse(chain.called.get());
        assertEquals(401, response.getStatus());
        String body = response.getContentAsString();
        assertTrue(body.contains("\"errorCode\":\"20090\""), body);
        assertTrue(body.contains("\"status\":401"), body);
        assertTrue(body.contains("\"path\":\"/v13/agent/list\""), body);
    }

    @Test
    @DisplayName("enforced:token 无效 → 401 + 20091")
    void enforcedWithBadToken() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        RecordingChain chain = new RecordingChain();

        run(filter(AuthMode.ENFORCED), request("GET", "/v13/agent/list", "not-a-jwt"), response, chain);

        assertFalse(chain.called.get());
        assertEquals(401, response.getStatus());
        assertTrue(response.getContentAsString().contains("\"errorCode\":\"20091\""));
    }

    @Test
    @DisplayName("enforced:token 已被吊销(登出后)→ 401 + 20091")
    void enforcedWithRevokedToken() throws Exception {
        revocationStore.revoked = true;
        MockHttpServletResponse response = new MockHttpServletResponse();
        RecordingChain chain = new RecordingChain();

        run(filter(AuthMode.ENFORCED), request("GET", "/v13/agent/list", issueToken(false)), response, chain);

        assertFalse(chain.called.get());
        assertEquals(401, response.getStatus());
        assertTrue(response.getContentAsString().contains("\"errorCode\":\"20091\""));
    }

    @Test
    @DisplayName("enforced:有效 token → 放行 + 上下文填好")
    void enforcedWithValidToken() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        RecordingChain chain = new RecordingChain();

        run(filter(AuthMode.ENFORCED), request("GET", "/v13/agent/list", issueToken(false)), response, chain);

        assertTrue(chain.called.get());
        assertEquals("u_1", chain.userIdInChain.get());
        assertEquals(200, response.getStatus());
    }

    @Test
    @DisplayName("enforced:放行名单里的登录接口不带 token 也放行")
    void enforcedPermitPath() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        RecordingChain chain = new RecordingChain();

        run(filter(AuthMode.ENFORCED), request("POST", "/v1/auth/login", null), response, chain);

        assertTrue(chain.called.get());
        assertEquals(200, response.getStatus());
    }

    @Test
    @DisplayName("enforced:初始密码没改 → 业务端点 403 + 20094,改密端点放行")
    void enforcedMustChangePassword() throws Exception {
        MockHttpServletResponse blocked = new MockHttpServletResponse();
        RecordingChain blockedChain = new RecordingChain();
        run(filter(AuthMode.ENFORCED), request("GET", "/v13/agent/list", issueToken(true)), blocked, blockedChain);

        assertFalse(blockedChain.called.get());
        assertEquals(403, blocked.getStatus());
        assertTrue(blocked.getContentAsString().contains("\"errorCode\":\"20094\""));

        MockHttpServletResponse allowed = new MockHttpServletResponse();
        RecordingChain allowedChain = new RecordingChain();
        run(filter(AuthMode.ENFORCED), request("POST", "/v1/auth/password", issueToken(true)), allowed, allowedChain);

        assertTrue(allowedChain.called.get());
        assertEquals(200, allowed.getStatus());
    }

    @Test
    @DisplayName("enforced:CORS 预检(OPTIONS)不拦 —— 拦了浏览器只报「跨域失败」")
    void enforcedOptionsPreflight() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        RecordingChain chain = new RecordingChain();

        run(filter(AuthMode.ENFORCED), request("OPTIONS", "/v13/agent/list", null), response, chain);

        assertTrue(chain.called.get());
        assertEquals(200, response.getStatus());
    }

    @Test
    @DisplayName("enforced:服务间 /internal/** 不要求用户 token")
    void enforcedInternalPath() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        RecordingChain chain = new RecordingChain();

        run(filter(AuthMode.ENFORCED), request("POST", "/internal/memory/turn", null), response, chain);

        assertTrue(chain.called.get());
        assertEquals(200, response.getStatus());
    }

    @Test
    @DisplayName("enforced:吊销存储不可用(Redis 挂)→ 503 + 20099,不放行(fail-closed)")
    void enforcedRevocationUnavailable() throws Exception {
        revocationStore.unavailable = true;
        MockHttpServletResponse response = new MockHttpServletResponse();
        RecordingChain chain = new RecordingChain();

        run(filter(AuthMode.ENFORCED), request("GET", "/v13/agent/list", issueToken(false)), response, chain);

        assertFalse(chain.called.get(), "查不到吊销记录时必须拒绝,不能当作没吊销");
        assertEquals(503, response.getStatus());
        assertTrue(response.getContentAsString().contains("\"errorCode\":\"20099\""));
    }

    @Test
    @DisplayName("shadow:吊销存储不可用 → 照常放行(迁移期不能因为 Redis 抖一下把线上打挂)")
    void shadowRevocationUnavailable() throws Exception {
        revocationStore.unavailable = true;
        MockHttpServletResponse response = new MockHttpServletResponse();
        RecordingChain chain = new RecordingChain();

        // shadow 下存储自己会降级(不抛);这里用抛异常的桩模拟「实现没按模式降级」的极端情况,
        // 过滤器必须兜住:shadow 不拦请求,最多当匿名处理
        try {
            run(filter(AuthMode.SHADOW), request("GET", "/v13/agent/list", issueToken(false)), response, chain);
        } catch (TokenRevocationUnavailableException e) {
            // 过滤器没接住 → 说明 shadow 也会被 Redis 拖死,这是缺陷
            org.junit.jupiter.api.Assertions.fail("shadow 模式下吊销存储不可用不该让请求失败");
        }

        assertTrue(chain.called.get());
        assertEquals(200, response.getStatus());
    }

    @Test
    @DisplayName("Authorization 头大小写不敏感(Bearer / bearer 都认)")
    void bearerCaseInsensitive() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/v13/agent/list");
        request.addHeader(JwtAuthFilter.AUTHORIZATION_HEADER, "bearer " + issueToken(false));
        MockHttpServletResponse response = new MockHttpServletResponse();
        RecordingChain chain = new RecordingChain();

        run(filter(AuthMode.ENFORCED), request, response, chain);

        assertTrue(chain.called.get());
        assertNotNull(chain.userIdInChain.get());
    }

    @Test
    @DisplayName("没配密钥 + enforced:过滤器不解析 token,缺 token 一律 401(不会「假鉴权」放行)")
    void enforcedWithoutSecretStillBlocks() throws Exception {
        AuthProperties properties = new AuthProperties();
        properties.setMode(AuthMode.ENFORCED);
        properties.getJwt().setSecret("");
        JwtAuthFilter filter = new JwtAuthFilter(properties, new JwtTokenProvider(properties), revocationStore);
        MockHttpServletResponse response = new MockHttpServletResponse();
        RecordingChain chain = new RecordingChain();

        run(filter, request("GET", "/v13/agent/list", null), response, chain);

        assertFalse(chain.called.get());
        assertEquals(401, response.getStatus());
    }

    /** 让编译器知道这个类型在签名里用得到(避免 import 被优化掉) */
    @SuppressWarnings("unused")
    private static void keepTypes(HttpServletRequest request, HttpServletResponse response) {
    }
}
