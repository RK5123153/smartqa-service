package com.smartqa.common.auth;

import java.time.Duration;
import java.time.Instant;

/**
 * token 吊销存储 —— JWT 是无状态的,登出/改密之后要让「已经发出去的 token」立刻作废,
 * 就得有个地方记一笔。
 *
 * <p>实现见 {@link RedisTokenRevocationStore}(Redis)。<b>Redis 不可用时的行为跟着模式走</b>:
 * <ul>
 *   <li><b>enforced → fail-closed</b>:三个方法都抛 {@link TokenRevocationUnavailableException}
 *       (安全优先于可用性:查不到吊销记录就放行,等于登出 / 改密在 Redis 抖动期间完全失效);</li>
 *   <li>🔴 以前 shadow 模式会 fail-open(降级为「不吊销」),现在<b>没有 shadow 了</b>:一律 fail-closed。</li>
 * </ul>
 */
public interface TokenRevocationStore {

    /**
     * 吊销单个 token(登出)。
     *
     * @param jti       token 唯一 ID
     * @param expiresAt token 原本的过期时间 —— 吊销记录只需活到它(过期后 token 本来就无效)
     * @throws TokenRevocationUnavailableException enforced 模式下存储不可用
     */
    void revokeToken(String jti, Instant expiresAt);

    /**
     * 吊销某用户「在某个时刻之前签发」的所有 token(改密 / 管理员强制下线)。
     *
     * @param userId       用户 ID
     * @param issuedBefore 这个时刻之前签发的 token 全部作废
     * @param ttl          吊销记录要活多久(≥ token 最大有效期即可)
     * @throws TokenRevocationUnavailableException enforced 模式下存储不可用
     */
    void revokeAllForUser(String userId, Instant issuedBefore, Duration ttl);

    /**
     * 这个 token 是不是已经被吊销了。
     *
     * @param principal 已通过签名校验的身份
     * @return true = 已吊销,过滤器应当拒掉
     * @throws TokenRevocationUnavailableException enforced 模式下存储不可用(过滤器回 503)
     */
    boolean isRevoked(AuthPrincipal principal);
}
