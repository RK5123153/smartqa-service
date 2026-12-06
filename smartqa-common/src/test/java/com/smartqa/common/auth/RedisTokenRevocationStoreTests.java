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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * {@link RedisTokenRevocationStore} 的单元测试 —— 钉死「Redis 不可用时跟着模式走」:
 * enforced 必须 fail-closed(抛异常 → 过滤器 503),shadow 才允许 fail-open。
 *
 * <p>这条是安全边界:enforced 下「查不到吊销记录就当没吊销」等于登出 / 改密在 Redis 抖动期间完全失效。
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

        // 单 token 没命中,但用户级截止时间晚于签发时间
        when(redis.hasKey(anyString())).thenReturn(Boolean.FALSE);
        when(valueOps.get(anyString())).thenReturn(String.valueOf(Instant.now().toEpochMilli()));
        assertTrue(store.isRevoked(principal()));

        // 用户级截止时间早于签发时间 → 没吊销
        when(valueOps.get(anyString()))
                .thenReturn(String.valueOf(Instant.now().minusSeconds(3600).toEpochMilli()));
        assertFalse(store.isRevoked(principal()));
    }
}
