package com.smartqa.auth.service;

import com.smartqa.common.auth.AuthProperties;
import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * 登录防爆破 —— 失败计数 + 锁定窗口(记录在 Redis)。
 *
 * <p>为什么必须有:登录接口<b>没有任何速率限制</b>,而种子账号还共用一个初始密码 ——
 * 不加这道闸,攻击者拿一份用户名字典 + 那个初始密码就能把账号挨个试出来。
 *
 * <p>口径:
 * <ul>
 *   <li>按<b>登录名</b>计数(小写归一):窗口内失败达到 {@code smartqa.auth.login.max-attempts} 次就锁
 *       {@code lock-duration};锁定期间<b>不管密码对不对</b>一律 429(不泄露密码是否正确)。</li>
 *   <li>登录成功清零计数和锁。</li>
 *   <li>⚠️ <b>已知的代价</b>:攻击者可以故意把某个账号锁住(DoS)。所以锁定窗口默认只给 15 分钟 ——
 *       再长就变成「谁都能让某个用户登不进去」。要更稳得配 IP 维度,本轮没做。</li>
 *   <li>Redis 不可用时跟着模式走:<b>enforced → 拒绝登录(503)</b>,shadow → 降级放行 + WARN。
 *       enforced 下拒绝是刻意的:此时既记不了失败次数也查不了锁,等于防爆破整个失效。</li>
 * </ul>
 */
@Slf4j
@Component
public class LoginAttemptGuard {

    private static final String FAIL_KEY_PREFIX = "smartqa:auth:login:fail:";
    private static final String LOCK_KEY_PREFIX = "smartqa:auth:login:lock:";

    /** WARN 限流:同一种降级最多每 30 秒打一条 */
    private static final long WARN_INTERVAL_MS = 30_000L;

    private final ObjectProvider<StringRedisTemplate> redisProvider;

    private final AuthProperties properties;

    private final AtomicLong lastWarnAt = new AtomicLong(0L);

    public LoginAttemptGuard(ObjectProvider<StringRedisTemplate> redisProvider, AuthProperties properties) {
        this.redisProvider = redisProvider;
        this.properties = properties;
    }

    /**
     * 已锁定就拒绝 —— 登录入口<b>第一件事</b>就调它(在查库、比对密码之前)。
     *
     * @throws BizException 已锁 → {@code AUTH_TOO_MANY_ATTEMPTS}(429);enforced + Redis 不可用 → 503
     */
    public void assertNotLocked(String username) {
        StringRedisTemplate redis = redisOrDegrade("检查登录锁定状态");
        if (redis == null) {
            return;
        }
        boolean locked;
        try {
            locked = Boolean.TRUE.equals(redis.hasKey(LOCK_KEY_PREFIX + key(username)));
        } catch (RuntimeException e) {
            handleUnavailable("检查登录锁定状态失败", e);
            return;
        }
        if (locked) {
            log.warn("[auth] 登录被拒:账号处于锁定窗口内 username={}", key(username));
            throw new BizException(ResponseCodeEnum.AUTH_TOO_MANY_ATTEMPTS);
        }
    }

    /**
     * 记一次失败 —— 达到上限就上锁。
     *
     * @throws BizException enforced + Redis 不可用 → 503
     */
    public void recordFailure(String username) {
        StringRedisTemplate redis = redisOrDegrade("记录登录失败次数");
        if (redis == null) {
            return;
        }
        AuthProperties.Login config = properties.getLogin();
        int maxAttempts = config.getMaxAttempts() > 0 ? config.getMaxAttempts() : 5;
        Duration window = positive(config.getWindow(), Duration.ofMinutes(15));
        Duration lockDuration = positive(config.getLockDuration(), Duration.ofMinutes(15));
        try {
            String failKey = FAIL_KEY_PREFIX + key(username);
            Long count = redis.opsForValue().increment(failKey);
            if (count == null) {
                return;
            }
            if (count == 1L) {
                // 第一次失败才给窗口 TTL:后续失败不续期,否则「一直试」永远不锁
                redis.expire(failKey, window);
            }
            if (count >= maxAttempts) {
                redis.opsForValue().set(LOCK_KEY_PREFIX + key(username), "1", lockDuration);
                log.warn("[auth] 登录名 {} 在 {} 分钟内失败 {} 次,锁定 {} 分钟",
                        key(username), window.toMinutes(), count, lockDuration.toMinutes());
            }
        } catch (RuntimeException e) {
            handleUnavailable("记录登录失败次数失败", e);
        }
    }

    /**
     * 登录成功:清零计数和锁。
     *
     * <p>⚠️ <b>清不掉也不阻断登录</b>:清零失败最多让这个账号「更早被锁」,不会放不该放的人进来 ——
     * 所以这里只打 WARN,不抛 503(否则用户会拿到一个已经签发好的 token 却看到报错)。
     */
    public void reset(String username) {
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis == null) {
            return;
        }
        try {
            redis.delete(java.util.List.of(FAIL_KEY_PREFIX + key(username), LOCK_KEY_PREFIX + key(username)));
        } catch (RuntimeException e) {
            warnThrottled("清登录失败计数失败(不影响本次登录):" + e.getMessage());
        }
    }

    private StringRedisTemplate redisOrDegrade(String what) {
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis != null) {
            return redis;
        }
        String message = "容器里没有 StringRedisTemplate,无法" + what;
        if (properties.isEnforced()) {
            log.warn("[auth] {} —— enforced 模式拒绝登录", message);
            throw new BizException(ResponseCodeEnum.AUTH_SERVICE_UNAVAILABLE);
        }
        warnThrottled(message + "(shadow 模式降级放行)");
        return null;
    }

    private void handleUnavailable(String what, RuntimeException cause) {
        String message = what + "(Redis 不可用?):" + cause.getMessage();
        if (properties.isEnforced()) {
            log.warn("[auth] {} —— enforced 模式拒绝登录", message);
            throw new BizException(ResponseCodeEnum.AUTH_SERVICE_UNAVAILABLE);
        }
        warnThrottled(message + " —— shadow 模式降级");
    }

    /** 登录名归一:去空白 + 小写;空串给个固定 key,免得拼出 "smartqa:auth:login:fail:" 这种裸 key */
    private static String key(String username) {
        if (username == null || username.isBlank()) {
            return "_blank_";
        }
        String normalized = username.trim().toLowerCase(Locale.ROOT);
        return normalized.length() > 120 ? normalized.substring(0, 120) : normalized;
    }

    private static Duration positive(Duration value, Duration fallback) {
        return (value == null || value.isNegative() || value.isZero()) ? fallback : value;
    }

    private void warnThrottled(String message) {
        long now = System.currentTimeMillis();
        long last = lastWarnAt.get();
        if (now - last < WARN_INTERVAL_MS || !lastWarnAt.compareAndSet(last, now)) {
            return;
        }
        log.warn("[auth] {}", message);
    }
}
