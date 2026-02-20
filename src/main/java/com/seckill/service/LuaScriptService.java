package com.seckill.service;

import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Lua脚本服务
 * 用于秒杀场景的原子操作
 * @author lvdaxianer
 * @date 2024
 */
@Service
public class LuaScriptService {

    private static final String SECKILL_STOCK_KEY = "seckill:stock:";
    private static final String SECKILL_USER_KEY = "seckill:user:";

    private final RedisTemplate<String, Object> redisTemplate;

    /**
     * 库存扣减脚本（仅库存）
     * 
     * 返回值：
     * -1: 商品不存在
     * -2: 库存不足
     * >=1: 扣减成功，返回剩余库存
     */
    private static final String DECREMENT_STOCK_SCRIPT = 
            "local stock = redis.call('get', KEYS[1]) " +
            "if stock == false then " +
            "    return -1 " +
            "end " +
            "if tonumber(stock) <= 0 then " +
            "    return -2 " +
            "end " +
            "local remaining = redis.call('decr', KEYS[1]) " +
            "return remaining";

    /**
     * 原子操作脚本：库存扣减 + 用户订单检查
     * 同时保证库存扣减和一人一单的原子性
     * 
     * KEYS[1]: 库存key (seckill:stock:{goodsId})
     * KEYS[2]: 用户订单key (seckill:user:{userId}:{goodsId})
     * ARGV[1]: 过期时间（秒）
     * 
     * 返回值：
     * -1: 库存key不存在
     * -2: 库存不足
     * -3: 用户已下单
     * 1: 扣减成功
     */
    private static final String DECREMENT_STOCK_WITH_ORDER_CHECK_SCRIPT = 
            "local stockKey = KEYS[1] " +
            "local userKey = KEYS[2] " +
            "local stock = redis.call('get', stockKey) " +
            "if stock == false then " +
            "    return -1 " +
            "end " +
            "if tonumber(stock) <= 0 then " +
            "    return -2 " +
            "end " +
            "if redis.call('exists', userKey) == 1 then " +
            "    return -3 " +
            "end " +
            "redis.call('decr', stockKey) " +
            "redis.call('set', userKey, '1', 'EX', tonumber(ARGV[1])) " +
            "return 1";

    /**
     * 检查并扣减库存（原子操作）
     * 
     * @param goodsId 商品ID
     * @return 剩余库存（-1商品不存在，-2库存不足）
     */
    @SuppressWarnings("unchecked")
    public Long decrementStock(Long goodsId) {
        String stockKey = SECKILL_STOCK_KEY + goodsId;
        
        DefaultRedisScript<Long> script = new DefaultRedisScript<>();
        script.setScriptText(DECREMENT_STOCK_SCRIPT);
        script.setResultType(Long.class);
        
        Long result = redisTemplate.execute(script, Collections.singletonList(stockKey));
        
        return result != null ? result : -1L;
    }

    /**
     * 原子操作：库存扣减 + 用户订单检查
     * 同时保证库存扣减和一人一单的原子性
     * 
     * @param goodsId 商品ID
     * @param userId 用户ID
     * @param expireTime 过期时间（秒）
     * @return 结果：1成功，-1商品不存在，-2库存不足，-3用户已下单
     */
    @SuppressWarnings("unchecked")
    public Long decrementStockWithOrderCheck(Long goodsId, Long userId, long expireTime) {
        String stockKey = SECKILL_STOCK_KEY + goodsId;
        String userKey = SECKILL_USER_KEY + userId + ":" + goodsId;
        
        DefaultRedisScript<Long> script = new DefaultRedisScript<>();
        script.setScriptText(DECREMENT_STOCK_WITH_ORDER_CHECK_SCRIPT);
        script.setResultType(Long.class);
        
        Long result = (Long) redisTemplate.execute(
            script,
            Arrays.asList(stockKey, userKey),
            expireTime
        );
        
        return result != null ? result : -1L;
    }

    /**
     * 回滚库存（扣减失败时使用）
     * 
     * @param goodsId 商品ID
     */
    public void rollbackStock(Long goodsId) {
        String stockKey = SECKILL_STOCK_KEY + goodsId;
        redisTemplate.opsForValue().increment(stockKey);
    }

    /**
     * 回滚用户订单标记（用于订单创建失败时）
     * 
     * @param userId 用户ID
     * @param goodsId 商品ID
     */
    public void rollbackUserOrder(Long userId, Long goodsId) {
        String userKey = SECKILL_USER_KEY + userId + ":" + goodsId;
        redisTemplate.delete(userKey);
    }

    /**
     * 尝试获取分布式锁（用于一人一单检查）
     * 
     * @param lockKey 锁key
     * @param expireTime 过期时间（毫秒）
     * @param waitTime 等待时间（毫秒）
     * @return 是否获取成功
     */
    public boolean tryLock(String lockKey, long expireTime, long waitTime) {
        return Boolean.TRUE.equals(redisTemplate.opsForValue().setIfAbsent(
                lockKey, 
                "1", 
                java.time.Duration.ofMillis(expireTime)
        ));
    }

    /**
     * 释放锁
     * 
     * @param lockKey 锁key
     */
    public void unlock(String lockKey) {
        redisTemplate.delete(lockKey);
    }

    public LuaScriptService(RedisTemplate<String, Object> redisTemplate) {
        this.redisTemplate = redisTemplate;
    }
}
