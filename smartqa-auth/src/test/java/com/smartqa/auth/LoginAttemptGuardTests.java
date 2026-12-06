package com.smartqa.auth;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.smartqa.auth.service.LoginAttemptGuard;
import com.smartqa.common.auth.AuthMode;
import com.smartqa.common.auth.AuthProperties;
import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

/**
 * {@link LoginAttemptGuard} 的单元测试 —— 不起 Spring 上下文,Redis 用 mock。
 *
 * <p>钉死三件事:锁着的账号一律 429(不管密码对不对)、达到上限就上锁、
 * enforced 模式下 Redis 不可用必须拒绝登录(fail-closed)。
 */
class LoginAttemptGuardTests {

    @SuppressWarnings("unchecked")
    private static ObjectProvider<StringRedisTemplate> provider(StringRedisTemplate redis) {
        ObjectProvider<StringRedisTemplate> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(redis);
        return provider;
    }

    private static AuthProperties properties(AuthMode mode) {
        AuthProperties properties = new AuthProperties();
        properties.setMode(mode);
        properties.getLogin().setMaxAttempts(3);
        properties.getLogin().setWindow(Duration.ofMinutes(15));
        properties.getLogin().setLockDuration(Duration.ofMinutes(15));
        return properties;
    }

    @Test
    @DisplayName("锁定窗口内 → 429 AUTH_TOO_MANY_ATTEMPTS")
    void locked() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.hasKey(contains("login:lock:"))).thenReturn(Boolean.TRUE);
        LoginAttemptGuard guard = new LoginAttemptGuard(provider(redis), properties(AuthMode.ENFORCED));

        BizException ex = assertThrows(BizException.class, () -> guard.assertNotLocked("Probe"));

        assertEquals(ResponseCodeEnum.AUTH_TOO_MANY_ATTEMPTS.getErrorCode(), ex.getErrorCode());
        assertEquals(429, ex.getHttpStatus().value());
    }

    @Test
    @DisplayName("没锁 → 放行")
    void notLocked() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.hasKey(anyString())).thenReturn(Boolean.FALSE);
        LoginAttemptGuard guard = new LoginAttemptGuard(provider(redis), properties(AuthMode.ENFORCED));

        assertDoesNotThrow(() -> guard.assertNotLocked("probe"));
    }

    @Test
    @DisplayName("失败计数:第一次失败给窗口 TTL;达到上限写锁")
    void recordFailureLocksAtMax() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.increment(anyString())).thenReturn(1L, 2L, 3L);
        LoginAttemptGuard guard = new LoginAttemptGuard(provider(redis), properties(AuthMode.ENFORCED));

        guard.recordFailure("probe");   // 1
        guard.recordFailure("probe");   // 2
        guard.recordFailure("probe");   // 3 = maxAttempts → 上锁

        // 只有第一次给 TTL(后续不续期,否则「一直试」永远不锁)
        verify(redis, times(1)).expire(contains("login:fail:"), eq(Duration.ofMinutes(15)));
        verify(valueOps, times(1)).set(contains("login:lock:"), eq("1"), eq(Duration.ofMinutes(15)));
    }

    @Test
    @DisplayName("失败计数没到上限 → 不上锁")
    void recordFailureBelowMax() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.increment(anyString())).thenReturn(1L);
        LoginAttemptGuard guard = new LoginAttemptGuard(provider(redis), properties(AuthMode.ENFORCED));

        guard.recordFailure("probe");

        verify(valueOps, never()).set(contains("login:lock:"), anyString(), any(Duration.class));
    }

    @Test
    @DisplayName("登录成功清零:两个 key 都删")
    void resetDeletesBothKeys() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        LoginAttemptGuard guard = new LoginAttemptGuard(provider(redis), properties(AuthMode.ENFORCED));

        guard.reset("Probe");

        verify(redis).delete(anyCollection());
    }

    @Test
    @DisplayName("enforced + 没有 Redis 客户端 → 拒绝登录(503),不是放行")
    void enforcedWithoutRedisRejects() {
        LoginAttemptGuard guard = new LoginAttemptGuard(provider(null), properties(AuthMode.ENFORCED));

        BizException ex = assertThrows(BizException.class, () -> guard.assertNotLocked("probe"));
        assertEquals(ResponseCodeEnum.AUTH_SERVICE_UNAVAILABLE.getErrorCode(), ex.getErrorCode());
        assertEquals(503, ex.getHttpStatus().value());

        assertThrows(BizException.class, () -> guard.recordFailure("probe"));
    }

    @Test
    @DisplayName("enforced + Redis 调用抛异常 → 拒绝登录(503)")
    void enforcedRedisErrorRejects() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.hasKey(anyString())).thenThrow(new IllegalStateException("connection refused"));
        LoginAttemptGuard guard = new LoginAttemptGuard(provider(redis), properties(AuthMode.ENFORCED));

        BizException ex = assertThrows(BizException.class, () -> guard.assertNotLocked("probe"));
        assertEquals(ResponseCodeEnum.AUTH_SERVICE_UNAVAILABLE.getErrorCode(), ex.getErrorCode());
    }

    @Test
    @DisplayName("shadow + Redis 不可用 → 降级放行(迁移期不能把登录打挂)")
    void shadowDegrades() {
        LoginAttemptGuard guard = new LoginAttemptGuard(provider(null), properties(AuthMode.SHADOW));

        assertDoesNotThrow(() -> guard.assertNotLocked("probe"));
        assertDoesNotThrow(() -> guard.recordFailure("probe"));
        assertDoesNotThrow(() -> guard.reset("probe"));
    }

    @Test
    @DisplayName("reset 清不掉也不阻断登录(只 WARN)")
    void resetFailureDoesNotThrow() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.delete(anyCollection())).thenThrow(new IllegalStateException("connection refused"));
        LoginAttemptGuard guard = new LoginAttemptGuard(provider(redis), properties(AuthMode.ENFORCED));

        assertDoesNotThrow(() -> guard.reset("probe"));
    }
}
