package com.smartqa.common.client;

/**
 * 限流器 —— <b>保护外部厂商账号</b>。
 *
 * <p>⚠️ <b>为什么是接口而不是直接用 Redis 那套</b>:单测里不该连 Redis,
 * 也不该真的被限流。所以调用方依赖的是这个接口,
 * 生产用 Redis 令牌桶实现,测试用「永远放行」的桩。
 */
public interface RateLimiter {

    /**
     * 拿一个令牌 —— 拿不到就等一小会儿再试。
     *
     * @param key       限流键(不同的外部服务用不同的键)
     * @param rate      每秒放行几个
     * @param capacity  桶容量(允许的突发量)
     * @param maxWaitMs 最长等多久(毫秒)
     * @return true = 放行;false = 放弃(调用方该降级)
     */
    boolean acquire(String key, int rate, int capacity, long maxWaitMs);

    /**
     * 永远放行 —— 单测用,以及「限流器本身不可用」时的降级实现。
     */
    RateLimiter ALLOW_ALL = (key, rate, capacity, maxWaitMs) -> true;
}
