package com.smartqa.common.auth;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicLong;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * 基于 Redis 的 token 吊销存储。
 *
 * <p>两类 key:
 * <ul>
 *   <li>{@code smartqa:auth:revoked:token:<jti>} —— 单个 token 登出;TTL = token 剩余寿命
 *       (token 过期后这条记录就没用了,自动清掉,不留垃圾);</li>
 *   <li>{@code smartqa:auth:revoked:user:<userId>} —— 值是「这个时刻之前签发的都作废」的毫秒时间戳;
 *       改密时写它,一次干掉该用户所有旧 token。</li>
 * </ul>
 *
 * <p>⚠️ <b>Redis 不可用时的行为跟着模式走</b>:
 * <ul>
 *   <li><b>enforced → fail-closed</b>:抛 {@link TokenRevocationUnavailableException},
 *       过滤器回 503、登出 / 改密回 503。理由:查不到吊销记录就放行,等于登出和改密在 Redis 抖动期间
 *       完全失效 —— 捡到旧 token 的人照样能用。此时<b>安全优先于可用性</b>。</li>
 *   <li><b>shadow → fail-open</b>:降级为「不吊销」+ WARN。迁移期不能因为 Redis 抖了一下就把线上打挂。</li>
 * </ul>
 * 两种模式都会打 WARN(限流 30 秒一条),enforced 那条要能被监控抓到。
 *
 * <p>⚠️ 容器里没有 {@code StringRedisTemplate}(某个模块把 redis starter 排掉了)时同样按上面两种模式处理,
 * 不会让应用启动失败。
 */
@Slf4j
@Component
public class RedisTokenRevocationStore implements TokenRevocationStore {

    private static final String TOKEN_KEY_PREFIX = "smartqa:auth:revoked:token:";
    private static final String USER_KEY_PREFIX = "smartqa:auth:revoked:user:";

    /** WARN 限流:同一种降级最多每 30 秒打一条,免得把日志刷爆 */
    private static final long WARN_INTERVAL_MS = 30_000L;

    private final ObjectProvider<StringRedisTemplate> redisProvider;

    private final AuthProperties properties;

    private final AtomicLong lastWarnAt = new AtomicLong(0L);

    public RedisTokenRevocationStore(ObjectProvider<StringRedisTemplate> redisProvider,
                                     AuthProperties properties) {
        this.redisProvider = redisProvider;
        this.properties = properties;
    }

    @Override
    public void revokeToken(String jti, Instant expiresAt) {
        if (jti == null || jti.isBlank()) {
            return;
        }
        StringRedisTemplate redis = redisOrDegrade("吊销 token");
        if (redis == null) {
            return;
        }
        try {
            long seconds = Duration.between(Instant.now(), expiresAt).getSeconds();
            if (seconds <= 0) {
                // 已经过期了,本来就无效,不用记
                return;
            }
            redis.opsForValue().set(TOKEN_KEY_PREFIX + jti, "1", Duration.ofSeconds(seconds));
        } catch (RuntimeException e) {
            handleUnavailable("写 token 吊销记录失败", e);
        }
    }

    @Override
    public void revokeAllForUser(String userId, Instant issuedBefore, Duration ttl) {
        if (userId == null || userId.isBlank()) {
            return;
        }
        StringRedisTemplate redis = redisOrDegrade("吊销用户全部 token");
        if (redis == null) {
            return;
        }
        try {
            Duration effectiveTtl = (ttl == null || ttl.isNegative() || ttl.isZero())
                    ? Duration.ofHours(12) : ttl;
            redis.opsForValue().set(USER_KEY_PREFIX + userId,
                    String.valueOf(issuedBefore.toEpochMilli()), effectiveTtl);
        } catch (RuntimeException e) {
            handleUnavailable("写用户级吊销记录失败", e);
        }
    }

    @Override
    public boolean isRevoked(AuthPrincipal principal) {
        if (principal == null) {
            return false;
        }
        StringRedisTemplate redis = redisOrDegrade("校验 token 是否已吊销");
        if (redis == null) {
            // shadow 模式的降级:查不到就当没吊销
            return false;
        }
        try {
            if (principal.jti() != null && !principal.jti().isBlank()
                    && Boolean.TRUE.equals(redis.hasKey(TOKEN_KEY_PREFIX + principal.jti()))) {
                return true;
            }
            String revokedBefore = redis.opsForValue().get(USER_KEY_PREFIX + principal.userId());
            if (revokedBefore != null && !revokedBefore.isBlank()) {
                try {
                    long cutoff = Long.parseLong(revokedBefore.trim());
                    // 签发时刻早于(或等于)吊销时刻 → 作废
                    if (principal.issuedAt() != null && principal.issuedAt().toEpochMilli() <= cutoff) {
                        return true;
                    }
                } catch (NumberFormatException e) {
                    warnThrottled("用户级吊销记录不是数字,忽略:" + revokedBefore);
                }
            }
            return false;
        } catch (RuntimeException e) {
            handleUnavailable("查吊销记录失败", e);
            return false;
        }
    }

    /**
     * 拿 Redis 客户端 —— 没有就按模式决定「降级」还是「拒绝」。
     *
     * @return 客户端;shadow 模式下降级时返回 {@code null}(调用方必须判空)
     * @throws TokenRevocationUnavailableException enforced 模式下客户端不存在
     */
    private StringRedisTemplate redisOrDegrade(String what) {
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis != null) {
            return redis;
        }
        String message = "容器里没有 StringRedisTemplate,无法" + what;
        if (properties.isEnforced()) {
            log.warn("[auth] {} —— enforced 模式拒绝", message);
            throw new TokenRevocationUnavailableException(message);
        }
        warnThrottled(message + "(shadow 模式降级)");
        return null;
    }

    /**
     * Redis 调用炸了 —— enforced 抛异常(fail-closed),shadow 降级(返回,当作没吊销)。
     */
    private void handleUnavailable(String what, RuntimeException cause) {
        String message = what + "(Redis 不可用?):" + cause.getMessage();
        if (properties.isEnforced()) {
            log.warn("[auth] {} —— enforced 模式拒绝", message);
            throw new TokenRevocationUnavailableException(message, cause);
        }
        warnThrottled(message + " —— shadow 模式降级");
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
