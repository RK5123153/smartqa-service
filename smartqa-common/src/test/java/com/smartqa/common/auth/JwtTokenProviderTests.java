package com.smartqa.common.auth;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link JwtTokenProvider} 的单元测试 —— 不起 Spring 上下文。
 *
 * <p>把「哪些 token 必须被拒」钉死:签名被改、密钥不对、alg=none、签发者不对、已过期。
 * 这些都是<b>安全边界</b>,少校验一项就是「任何人伪造一个 token 就能冒充管理员」。
 */
class JwtTokenProviderTests {

    private static final String SECRET = "test-secret-for-unit-tests-0123456789abcdef";

    private static AuthProperties properties(String secret, String issuer, Duration ttl) {
        AuthProperties properties = new AuthProperties();
        properties.getJwt().setSecret(secret);
        properties.getJwt().setIssuer(issuer);
        properties.getJwt().setTtl(ttl);
        return properties;
    }

    private static JwtTokenProvider provider() {
        return new JwtTokenProvider(properties(SECRET, "smartqa", Duration.ofHours(12)));
    }

    @Test
    @DisplayName("签发 → 解析:身份字段原样拿回来")
    void roundTrip() {
        JwtTokenProvider provider = provider();
        JwtTokenProvider.IssuedToken issued = provider.issue("u_01daf2b30b24", "probe", "探针", true);

        Optional<AuthPrincipal> parsed = provider.parse(issued.token());

        assertTrue(parsed.isPresent());
        AuthPrincipal principal = parsed.get();
        assertEquals("u_01daf2b30b24", principal.userId());
        assertEquals("probe", principal.username());
        assertEquals("探针", principal.displayName());
        assertEquals(issued.jti(), principal.jti());
        assertTrue(principal.mustChangePassword(), "mcp 声明要能带回来(强制改密靠它)");
        assertEquals(issued.expiresAt().getEpochSecond(), principal.expiresAt().getEpochSecond());
    }

    @Test
    @DisplayName("payload 被改(签名对不上)→ 拒")
    void tamperedPayload() {
        JwtTokenProvider provider = provider();
        String token = provider.issue("u_1", "user1", null, false).token();

        String[] parts = token.split("\\.");
        // 把 payload 换成另一段合法 base64url(伪造 sub=admin),签名保持原样
        String forgedPayload = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"sub\":\"admin\"}".getBytes(StandardCharsets.UTF_8));
        String forged = parts[0] + "." + forgedPayload + "." + parts[2];

        assertTrue(provider.parse(forged).isEmpty());
    }

    @Test
    @DisplayName("换一把密钥 → 拒")
    void wrongSecret() {
        String token = provider().issue("u_1", "user1", null, false).token();
        JwtTokenProvider other = new JwtTokenProvider(
                properties("another-secret-0123456789abcdefghijklmn", "smartqa", Duration.ofHours(12)));

        assertTrue(other.parse(token).isEmpty());
    }

    @Test
    @DisplayName("alg=none 的伪造 token → 拒(签名段留空)")
    void algNoneRejected() {
        JwtTokenProvider provider = provider();
        String header = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"alg\":\"none\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        String payload = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"iss\":\"smartqa\",\"sub\":\"admin\",\"exp\":9999999999}"
                        .getBytes(StandardCharsets.UTF_8));

        assertTrue(provider.parse(header + "." + payload + ".").isEmpty());
        assertTrue(provider.parse(header + "." + payload + ".x").isEmpty());
    }

    @Test
    @DisplayName("签发者对不上 → 拒")
    void wrongIssuer() {
        String token = provider().issue("u_1", "user1", null, false).token();
        JwtTokenProvider other = new JwtTokenProvider(properties(SECRET, "other-system", Duration.ofHours(12)));

        assertTrue(other.parse(token).isEmpty());
    }

    @Test
    @DisplayName("已过期 → 拒")
    void expired() {
        JwtTokenProvider provider = new JwtTokenProvider(properties(SECRET, "smartqa", Duration.ofSeconds(-10)));
        String token = provider.issue("u_1", "user1", null, false).token();

        assertTrue(provider.parse(token).isEmpty());
    }

    @Test
    @DisplayName("不是三段结构 / null / 空串 → 拒(不抛异常)")
    void malformed() {
        JwtTokenProvider provider = provider();

        assertTrue(provider.parse(null).isEmpty());
        assertTrue(provider.parse("").isEmpty());
        assertTrue(provider.parse("abc").isEmpty());
        assertTrue(provider.parse("a.b.c.d").isEmpty());
        assertTrue(provider.parse("!!!.???.###").isEmpty());
    }

    @Test
    @DisplayName("没配密钥:shadow 模式不解析、签发直接抛;enforced 模式启动就失败")
    void secretMissing() {
        AuthProperties shadow = properties("", "smartqa", Duration.ofHours(12));
        JwtTokenProvider provider = new JwtTokenProvider(shadow);

        assertFalse(provider.isEnabled());
        assertTrue(provider.parse("whatever").isEmpty());
        assertThrows(IllegalStateException.class, () -> provider.issue("u_1", "user1", null, false));
        // shadow 模式启动校验只打 WARN,不抛
        provider.validateOnStartup();

        AuthProperties enforced = properties("", "smartqa", Duration.ofHours(12));
        enforced.setMode(AuthMode.ENFORCED);
        assertThrows(IllegalStateException.class,
                () -> new JwtTokenProvider(enforced).validateOnStartup());
    }

    @Test
    @DisplayName("密钥短于 32 字符:enforced 模式启动失败(HS256 要 256 位)")
    void secretTooShort() {
        AuthProperties enforced = properties("short", "smartqa", Duration.ofHours(12));
        enforced.setMode(AuthMode.ENFORCED);

        assertThrows(IllegalStateException.class,
                () -> new JwtTokenProvider(enforced).validateOnStartup());
    }
}
