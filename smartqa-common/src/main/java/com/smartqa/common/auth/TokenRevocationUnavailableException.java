package com.smartqa.common.auth;

/**
 * 吊销存储不可用 —— Redis 挂着 / 容器里没有 {@code StringRedisTemplate},**没法确认这个 token 是否已被吊销**。
 *
 * <p>⚠️ <b>enforced 模式下必须拒绝请求</b>(fail-closed):此时安全优先于可用性 ——
 * 「查不到吊销记录就当没吊销」等于登出和改密在 Redis 抖动期间完全失效,
 * 捡到旧 token 的人照样能用。
 * 🔴 以前 shadow 模式下不抛(继续 fail-open),现在没有 shadow 了:一律抛。
 *
 * <p>由 {@link JwtAuthFilter} 接住 → 503 + {@code AUTH_SERVICE_UNAVAILABLE}(20099);
 * 业务侧(auth 模块的登出 / 改密)自己 catch 后换成 {@code BizException}。
 */
public class TokenRevocationUnavailableException extends RuntimeException {

    public TokenRevocationUnavailableException(String message) {
        super(message);
    }

    public TokenRevocationUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
