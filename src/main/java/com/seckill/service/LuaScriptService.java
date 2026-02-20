package com.seckill.service;

import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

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

    private final RedisTemplate<String, Object> redisTemplate;

    /**
     * 库存扣减脚本
     * 原子操作：检查库存并扣减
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
     * 回滚库存（扣减失败时使用）
     * 
     * @param goodsId 商品ID
     */
    public void rollbackStock(Long goodsId) {
        String stockKey = SECKILL_STOCK_KEY + goodsId;
        redisTemplate.opsForValue().increment(stockKey);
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
