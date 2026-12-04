package com.smartqa.common.support;

import com.smartqa.common.client.RateLimiter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 基于 Redis 的令牌桶限流器 —— <b>保护外部厂商账号</b>。
 *
 * <p>⚠️ <b>为什么需要它</b>:向量化 worker 有 20 个消费线程,重排/嵌入都是打百炼的外部调用。
 * 20 个线程同时发请求,轻则被厂商限流(报错),重则把账号打到欠费。
 * 限流器把这股并发压平 —— **限的是「外部调用次数」,不是「线程数」**。
 *
 * <p>⚠️ <b>Redis 挂了要放行</b>:限流器是保护措施,不是业务必需。
 * 它自己挂了却把主流程堵住,那是本末倒置。所以取不到令牌时如果判定是
 * 「Redis 不可用」,直接放行(见下面的降级逻辑)。
 *
 * <p>⚠️ <b>用 Lua 保证原子性</b>:「取令牌 + 补桶」必须一步完成,
 * 分两步做的话并发下会超发(令牌被取走了但桶没补上,或者反过来)。
 */
@Component
@Slf4j
public class RedisRateLimiter implements RateLimiter {

    /**
     * 令牌桶脚本 —— 一段 Lua 干完「看有没有令牌 / 取一个 / 补桶」。
     *
     * <p>返回 1 = 放行,0 = 该等了。
     */
    private static final DefaultRedisScript<Long> TOKEN_BUCKET = new DefaultRedisScript<>("""
            local key       = KEYS[1]
            local rate      = tonumber(ARGV[1])      -- 每秒补几个令牌
            local capacity  = tonumber(ARGV[2])      -- 桶最多存几个
            local now       = tonumber(ARGV[3])      -- 当前时间(毫秒)
            local ttl       = tonumber(ARGV[4])      -- 桶的过期时间(秒)

            local data      = redis.call('HMGET', key, 'tokens', 'ts')
            local tokens    = tonumber(data[1])
            local ts        = tonumber(data[2])
            if tokens == nil or ts == nil then
              tokens = capacity
              ts = now
            end

            -- 按流逝的时间补令牌(桶最多 capacity 个)
            local elapsed = math.floor((now - ts) / 1000)
            if elapsed > 0 then
              tokens = math.min(capacity, tokens + elapsed * rate)
              ts = now
            end

            local allowed = 0
            if tokens >= 1 then
              tokens = tokens - 1
              allowed = 1
            end

            redis.call('HSET', key, 'tokens', tokens, 'ts', ts)
            redis.call('EXPIRE', key, ttl)
            return allowed
            """, Long.class);

    /** Redis 客户端 */
    private final StringRedisTemplate redis;

    public RedisRateLimiter(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /**
     * 拿一个令牌 —— 拿不到就<b>等</b>一小会儿再试。
     *
     * @param key       限流键(不同的外部服务用不同的键)
     * @param rate      每秒放行几个
     * @param capacity  桶容量(允许的突发量)
     * @param maxWaitMs 最长等多久(毫秒)
     * @return true = 放行;false = 放弃(调用方该降级)
     */
    @Override
    public boolean acquire(String key, int rate, int capacity, long maxWaitMs) {
        long deadline = System.currentTimeMillis() + maxWaitMs;
        int ttl = Math.max(60, (int) (rate * 10));
        while (true) {
            try {
                Long allowed = redis.execute(TOKEN_BUCKET, List.of(key),
                        String.valueOf(rate), String.valueOf(capacity),
                        String.valueOf(System.currentTimeMillis()), String.valueOf(ttl));
                if (allowed != null && allowed == 1L) {
                    return true;
                }
            } catch (RuntimeException e) {
                // ⚠️ Redis 不可用 → **放行**:限流器是保护措施,不是业务必需。
                //    它自己挂了却把主流程堵住,那是本末倒置。
                log.warn("[rate-limit] Redis 不可用,放行(限流降级): {}", e.getMessage());
                return true;
            }
            if (System.currentTimeMillis() >= deadline) {
                log.warn("[rate-limit] 等待 {} ms 也没拿到令牌,放弃", key);
                return false;
            }
            try {
                Thread.sleep(Math.min(100, Math.max(10, 1000 / Math.max(1, rate))));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
    }
}
