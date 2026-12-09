package com.smartqa.common.auth;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link RedisTokenRevocationStore} 的单元测试 —— 钉死两件容易写错的事:
 *
 * <ol>
 *   <li><b>Redis 不可用时跟着模式走</b>:enforced 必须 fail-closed(抛异常 → 过滤器 503),
 *       shadow 才允许 fail-open。这条是安全边界:enforced 下「查不到吊销记录就当没吊销」
 *       等于登出 / 改密在 Redis 抖动期间完全失效。</li>
 *   <li><b>用户级吊销按秒比、严格小于</b> —— JWT 的 {@code iat} 只有秒精度。
 *       早先按毫秒 + {@code <=} 写,T24 联调实测把「改密后同一秒内重新登录」签发的 token
 *       也判成已吊销(改密 13:22:31.109 → 新 token 的 iat=13:22:31.000 < cutoff 毫秒值),
 *       而前端改密后<b>立刻</b>重新登录正是标准流程 —— 那条路径会 100% 撞上。</li>
 * </ol>
 */
class RedisTokenRevocationStoreTests {

    @SuppressWarnings("unchecked")
    private static ObjectProvider<StringRedisTemplate> provider(StringRedisTemplate redis) {
        ObjectProvider<StringRedisTemplate> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(redis);
        return provider;
    }

    private static AuthProperties properties(AuthMode mode) {
        AuthProperties properties = new AuthProperties();
        properties.setMode(mode);
        return properties;
    }

    private static AuthPrincipal principal() {
        return new AuthPrincipal("u_1", "user1", null, "jti-1",
                Instant.now().minusSeconds(60), Instant.now().plusSeconds(3600), false);
    }

    private static AuthPrincipal principal(Instant issuedAt, String jti) {
        return new AuthPrincipal("100002", "t24-verify", "T24 联调账号", jti,
                issuedAt, issuedAt.plusSeconds(3600), false);
    }

    // ──────────── Redis 不可用:enforced 拒绝 / shadow 降级 ────────────

    @Test
    @DisplayName("enforced + 没有 Redis 客户端 → 三个方法都抛(拒绝)")
    void enforcedWithoutClientThrows() {
        RedisTokenRevocationStore store =
                new RedisTokenRevocationStore(provider(null), properties(AuthMode.ENFORCED));

        assertThrows(TokenRevocationUnavailableException.class, () -> store.isRevoked(principal()));
        assertThrows(TokenRevocationUnavailableException.class,
                () -> store.revokeToken("jti-1", Instant.now().plusSeconds(600)));
        assertThrows(TokenRevocationUnavailableException.class,
                () -> store.revokeAllForUser("u_1", Instant.now(), Duration.ofHours(12)));
    }

    @Test
    @DisplayName("enforced + Redis 调用抛异常 → 抛(拒绝)")
    void enforcedRedisErrorThrows() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.hasKey(anyString())).thenThrow(new IllegalStateException("connection refused"));
        RedisTokenRevocationStore store =
                new RedisTokenRevocationStore(provider(redis), properties(AuthMode.ENFORCED));

        assertThrows(TokenRevocationUnavailableException.class, () -> store.isRevoked(principal()));
    }

    @Test
    @DisplayName("shadow + Redis 不可用 → 降级:不抛,当作没吊销")
    void shadowDegrades() {
        RedisTokenRevocationStore store =
                new RedisTokenRevocationStore(provider(null), properties(AuthMode.SHADOW));

        assertFalse(store.isRevoked(principal()));
        assertDoesNotThrow(() -> store.revokeToken("jti-1", Instant.now().plusSeconds(600)));
        assertDoesNotThrow(() -> store.revokeAllForUser("u_1", Instant.now(), Duration.ofHours(12)));
    }

    // ──────────── 正常路径 ────────────

    @Test
    @DisplayName("正常路径:token key 命中 → 已吊销;用户级截止时间晚于签发时间 → 已吊销")
    void revokedDetection() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        // 单 token 命中
        when(redis.hasKey(anyString())).thenReturn(Boolean.TRUE);
        RedisTokenRevocationStore store =
                new RedisTokenRevocationStore(provider(redis), properties(AuthMode.ENFORCED));
        assertTrue(store.isRevoked(principal()));

        // 单 token 没命中,但用户级截止时间(秒)晚于签发时间
        when(redis.hasKey(anyString())).thenReturn(Boolean.FALSE);
        when(valueOps.get(anyString())).thenReturn(String.valueOf(Instant.now().getEpochSecond()));
        assertTrue(store.isRevoked(principal()));

        // 用户级截止时间早于签发时间 → 没吊销
        when(valueOps.get(anyString()))
                .thenReturn(String.valueOf(Instant.now().minusSeconds(3600).getEpochSecond()));
        assertFalse(store.isRevoked(principal()));
    }

    // ──────────── ⚠️ 秒级边界(回归钉子)────────────

    @Test
    @DisplayName("用户级吊销:token 早于 cutoff 一秒 → 已吊销")
    void userCutoffRevokesOlderToken() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(redis.hasKey(anyString())).thenReturn(Boolean.FALSE);
        Instant cutoff = Instant.parse("2026-12-09T13:22:31.109Z");
        when(valueOps.get(anyString())).thenReturn(String.valueOf(cutoff.getEpochSecond()));

        RedisTokenRevocationStore store =
                new RedisTokenRevocationStore(provider(redis), properties(AuthMode.ENFORCED));

        assertTrue(store.isRevoked(principal(cutoff.minusSeconds(1), "jti-old")));
    }

    @Test
    @DisplayName("用户级吊销:token 与 cutoff 同一秒(改密后立刻重新登录)→ 不吊销")
    void userCutoffKeepsSameSecondToken() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(redis.hasKey(anyString())).thenReturn(Boolean.FALSE);
        Instant cutoff = Instant.parse("2026-12-09T13:22:31.109Z");
        when(valueOps.get(anyString())).thenReturn(String.valueOf(cutoff.getEpochSecond()));

        RedisTokenRevocationStore store =
                new RedisTokenRevocationStore(provider(redis), properties(AuthMode.ENFORCED));

        // 同一秒内签发(JWT iat 被截到秒)—— 必须放行,否则「改密后重新登录」直接失效
        assertFalse(store.isRevoked(principal(Instant.ofEpochSecond(cutoff.getEpochSecond()), "jti-new")));
        // cutoff 之后签发的当然也放行
        assertFalse(store.isRevoked(principal(cutoff.plusSeconds(5), "jti-newer")));
    }

    @Test
    @DisplayName("吊销记录写的是秒(不是毫秒)—— 写错单位会让上面的边界判断全错")
    void writesSecondsNotMillis() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        Instant issuedBefore = Instant.parse("2026-12-09T13:22:31.109Z");

        RedisTokenRevocationStore store =
                new RedisTokenRevocationStore(provider(redis), properties(AuthMode.ENFORCED));
        store.revokeAllForUser("100002", issuedBefore, Duration.ofHours(12));

        verify(valueOps).set(contains("revoked:user:100002"),
                eq(String.valueOf(issuedBefore.getEpochSecond())),
                eq(Duration.ofHours(12)));
    }

    @Test
    @DisplayName("兼容修复前写入的**毫秒**记录 —— 否则阈值变天文数字,该用户所有新 token 全被误判吊销")
    void legacyMillisRecordIsConverted() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(redis.hasKey(anyString())).thenReturn(Boolean.FALSE);
        Instant cutoff = Instant.parse("2026-12-09T13:22:31.109Z");
        // 旧版本写的是毫秒
        when(valueOps.get(anyString())).thenReturn(String.valueOf(cutoff.toEpochMilli()));

        RedisTokenRevocationStore store =
                new RedisTokenRevocationStore(provider(redis), properties(AuthMode.ENFORCED));

        // cutoff 之前签发的 → 仍然吊销(旧记录的语义不能丢)
        assertTrue(store.isRevoked(principal(cutoff.minusSeconds(1), "jti-old")));
        // cutoff 之后签发的 → 必须放行(2026-12-09 实测:没做这个兼容时这里会返回 true,全站 401)
        assertFalse(store.isRevoked(principal(cutoff.plusSeconds(60), "jti-new")));
    }
}
