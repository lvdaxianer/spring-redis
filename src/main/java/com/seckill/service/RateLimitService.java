package com.seckill.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.concurrent.TimeUnit;

/**
 * 限流服务
 * 使用令牌桶算法实现滑动窗口限流
 * @author lvdaxianer
 * @date 2024
 */
@Service
public class RateLimitService {

    private static final Logger logger = LoggerFactory.getLogger(RateLimitService.class);

    private static final String RATE_LIMIT_KEY = "rate:limit:";
    private static final String RATE_TOKEN_KEY = "rate:token:";

    @Autowired
    private RedisTemplate<String, Object> redisTemplate;

    /**
     * 令牌桶算法限流
     * 
     * 原理：有一个固定大小的桶，以固定速率向桶中添加令牌
     * 请求到来时，从桶中获取令牌，获取成功则允许通过，获取失败则拒绝
     * 
     * @param key 限流key（可以是用户ID、IP等）
     * @param maxRequests 最大请求数（桶的大小）
     * @param timeWindow 时间窗口（秒）
     * @return 是否允许通过
     * 
     * 代码位置: 本文件
     */
    public boolean tryAcquire(String key, int maxRequests, int timeWindow) {
        String limitKey = RATE_LIMIT_KEY + key;
        
        // Lua脚本实现原子性操作
        String script = 
            "local current = redis.call('incr', KEYS[1]) " +
            "if current == 1 then " +
            "    redis.call('expire', KEYS[1], ARGV[1]) " +
            "end " +
            "if current > tonumber(ARGV[2]) then " +
            "    return 0 " +
            "end " +
            "return 1";
        
        DefaultRedisScript<Long> redisScript = new DefaultRedisScript<>(script, Long.class);
        Long result = redisTemplate.execute(redisScript, Collections.singletonList(limitKey), 
                String.valueOf(timeWindow), String.valueOf(maxRequests));
        
        boolean allowed = result != null && result == 1L;
        
        if (!allowed) {
            logger.warn("限流触发, key: {}, current: {}", key, 
                    redisTemplate.opsForValue().get(limitKey));
        }
        
        return allowed;
    }

    /**
     * 滑动窗口限流
     * 
     * 原理：将时间窗口划分为多个小窗口，统计每个小窗口的请求数
     * 根据滑动窗口内的总请求数判断是否限流
     * 
     * @param key 限流key
     * @param maxRequests 最大请求数
     * @param windowSize 窗口大小（秒）
     * @return 是否允许通过
     * 
     * 代码位置: 本文件
     */
    public boolean slidingWindowTryAcquire(String key, int maxRequests, int windowSize) {
        String limitKey = RATE_LIMIT_KEY + "sliding:" + key;
        long currentTime = System.currentTimeMillis();
        
        // Lua脚本实现滑动窗口
        String script = 
            "redis.call('zremrangebyscore', KEYS[1], 0, ARGV[2]) " +
            "local current = redis.call('zcard', KEYS[1]) " +
            "if current < tonumber(ARGV[3]) then " +
            "    redis.call('zadd', KEYS[1], ARGV[1], ARGV[1] .. math.random()) " +
            "    redis.call('expire', KEYS[1], ARGV[4]) " +
            "    return 1 " +
            "end " +
            "return 0";
        
        DefaultRedisScript<Long> redisScript = new DefaultRedisScript<>(script, Long.class);
        Long result = redisTemplate.execute(redisScript, Collections.singletonList(limitKey),
                String.valueOf(currentTime), 
                String.valueOf(currentTime - windowSize * 1000),
                String.valueOf(maxRequests),
                String.valueOf(windowSize));
        
        return result != null && result == 1L;
    }

    /**
     * 令牌桶限流（更精确的限流）
     * 
     * 原理：固定速率向桶中添加令牌，桶满则丢弃
     * 请求消耗令牌，令牌不足则拒绝
     * 
     * @param key 限流key
     * @param capacity 桶的容量（最大令牌数）
     * @param rate 每秒添加的令牌数
     * @return 是否允许通过
     * 
     * 代码位置: 本文件
     */
    public boolean tokenBucketTryAcquire(String key, int capacity, int rate) {
        String tokenKey = RATE_TOKEN_KEY + key;
        long now = System.currentTimeMillis();
        
        // Lua脚本实现令牌桶
        String script = 
            "local last = redis.call('get', KEYS[1] .. ':last') " +
            "local tokens = redis.call('get', KEYS[1] .. ':tokens') " +
            "local now = tonumber(ARGV[1]) " +
            "local capacity = tonumber(ARGV[2]) " +
            "local rate = tonumber(ARGV[3]) " +
            "if not last then last = 0 end " +
            "if not tokens then tokens = capacity end " +
            "last = tonumber(last) " +
            "tokens = tonumber(tokens) " +
            "local add = math.floor((now - last) / 1000 * rate) " +
            "tokens = math.min(capacity, tokens + add) " +
            "if tokens >= 1 then " +
            "    tokens = tokens - 1 " +
            "    redis.call('set', KEYS[1] .. ':tokens', tokens) " +
            "    redis.call('set', KEYS[1] .. ':last', now) " +
            "    return 1 " +
            "end " +
            "return 0";
        
        DefaultRedisScript<Long> redisScript = new DefaultRedisScript<>(script, Long.class);
        Long result = redisTemplate.execute(redisScript, Collections.singletonList(tokenKey),
                String.valueOf(now), String.valueOf(capacity), String.valueOf(rate));
        
        return result != null && result == 1L;
    }

    /**
     * 基于IP的限流
     * 
     * @param ip 客户端IP地址
     * @param maxRequests 最大请求数
     * @param timeWindow 时间窗口（秒）
     * @return 是否允许通过
     * 
     * 代码位置: 本文件
     */
    public boolean tryAcquireByIp(String ip, int maxRequests, int timeWindow) {
        return tryAcquire("ip:" + ip, maxRequests, timeWindow);
    }

    /**
     * 基于用户的限流
     * 
     * @param userId 用户ID
     * @param maxRequests 最大请求数
     * @param timeWindow 时间窗口（秒）
     * @return 是否允许通过
     * 
     * 代码位置: 本文件
     */
    public boolean tryAcquireByUser(Long userId, int maxRequests, int timeWindow) {
        return tryAcquire("user:" + userId, maxRequests, timeWindow);
    }

    /**
     * 获取当前限流器的请求数
     * 
     * @param key 限流key
     * @return 当前请求数
     * 
     * 代码位置: 本文件
     */
    public long getCurrentCount(String key) {
        String limitKey = RATE_LIMIT_KEY + key;
        Object value = redisTemplate.opsForValue().get(limitKey);
        return value != null ? Long.parseLong(value.toString()) : 0;
    }
}
