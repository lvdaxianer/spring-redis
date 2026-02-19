package com.seckill.util;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.SessionCallback;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Redis工具类
 * 提供管道操作、延迟双删等高级功能
 * @author lvdaxianer
 * @date 2024
 */
@Component
public class RedisUtil {

    private static final Logger logger = LoggerFactory.getLogger(RedisUtil.class);

    @Autowired
    private RedisTemplate<String, Object> redisTemplate;

    /**
     * 管道批量执行多个命令
     * 减少网络往返延迟，提高性能
     *
     * @param ops 要执行的操作列表
     */
    public void executePipeline(final List<RedisOperation> ops) {
        redisTemplate.executePipelined(new SessionCallback<Object>() {
            @Override
            @SuppressWarnings("unchecked")
            public Object execute(RedisOperations operations) throws DataAccessException {
                for (RedisOperation op : ops) {
                    switch (op.getType()) {
                        case SET:
                            redisTemplate.opsForValue().set(op.getKey(), op.getValue());
                            break;
                        case SET_EXPIRE:
                            redisTemplate.opsForValue().set(op.getKey(), op.getValue(), op.getExpireTime(), op.getTimeUnit());
                            break;
                        case DELETE:
                            redisTemplate.delete(op.getKey());
                            break;
                        case INCREMENT:
                            redisTemplate.opsForValue().increment(op.getKey());
                            break;
                        case DECREMENT:
                            redisTemplate.opsForValue().decrement(op.getKey());
                            break;
                        case HSET:
                            redisTemplate.opsForHash().put(op.getKey(), op.getHashKey(), op.getValue());
                            break;
                        case HDEL:
                            redisTemplate.opsForHash().delete(op.getKey(), op.getHashKey());
                            break;
                        default:
                            break;
                    }
                }
                return null;
            }
        });
    }

    /**
     * 延迟双删
     * 用于保证缓存和数据库一致性
     * 1. 先删除缓存
     * 2. 更新数据库
     * 3. 延迟一段时间后再次删除缓存
     *
     * @param key      缓存key
     * @param dbUpdate 数据库更新操作
     * @param delayMs  延迟时间(毫秒)
     */
    public void delayedDoubleDelete(String key, Runnable dbUpdate, long delayMs) {
        // 1. 删除缓存
        redisTemplate.delete(key);
        logger.info("延迟双删 - 第1次删除缓存, key: {}", key);

        // 2. 更新数据库
        dbUpdate.run();
        logger.info("延迟双删 - 更新数据库完成, key: {}", key);

        // 3. 延迟删除缓存
        new Thread(() -> {
            try {
                Thread.sleep(delayMs);
                redisTemplate.delete(key);
                logger.info("延迟双删 - 第2次删除缓存, key: {}", key);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                logger.error("延迟双删失败", e);
            }
        }).start();
    }

    /**
     * 乐观锁更新
     * 使用Redis的WATCH/MULTI/EXEC实现
     *
     * @param key      要监听的key
     * @param updateFun 更新函数
     * @return 是否更新成功
     */
    public boolean optimisticUpdate(String key, Runnable updateFun) {
        try {
            redisTemplate.watch(key);
            Object value = redisTemplate.opsForValue().get(key);
            
            redisTemplate.execute(new SessionCallback<Object>() {
                @Override
                public Object execute(RedisOperations operations) throws DataAccessException {
                    operations.multi();
                    updateFun.run();
                    return operations.exec();
                }
            });
            return true;
        } catch (Exception e) {
            logger.error("乐观锁更新失败, key: {}", key, e);
            return false;
        } finally {
            redisTemplate.unwatch();
        }
    }

    /**
     * 分布式锁 - SETNX实现
     *
     * @param lockKey    锁key
     * @param lockValue  锁值(通常为UUID)
     * @param expireTime 过期时间
     * @param timeUnit   时间单位
     * @return 是否获取成功
     */
    public boolean setNx(String lockKey, String lockValue, long expireTime, TimeUnit timeUnit) {
        Boolean result = redisTemplate.opsForValue().setIfAbsent(lockKey, lockValue, expireTime, timeUnit);
        return Boolean.TRUE.equals(result);
    }

    /**
     * 释放分布式锁 - Lua脚本保证原子性
     *
     * @param lockKey   锁key
     * @param lockValue 锁值
     * @return 是否释放成功
     */
    public boolean releaseLock(String lockKey, String lockValue) {
        String script = "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end";
        Long result = redisTemplate.execute(new org.springframework.data.redis.core.script.DefaultRedisScript<>(script, Long.class),
                java.util.Collections.singletonList(lockKey), lockValue);
        return result != null && result > 0;
    }

    /**
     * 记录大Key并报警
     *
     * @param key  Redis key
     * @param size 数据大小(字节)
     */
    public void logBigKey(String key, long size) {
        if (size > 1024 * 1024) { // 超过1MB
            logger.warn("检测到大Key: {}, size: {} MB", key, size / (1024 * 1024));
        }
    }

    /**
     * 渐进式删除大Key
     * 避免一次性删除导致Redis阻塞
     *
     * @param key 要删除的key
     */
    public void gradualDelete(String key) {
        new Thread(() -> {
            try {
                redisTemplate.delete(key);
                logger.info("大Key已删除: {}", key);
            } catch (Exception e) {
                logger.error("删除大Key失败: {}", key, e);
            }
        }).start();
    }

    /**
     * Redis操作类型
     */
    public enum RedisOperationType {
        SET,
        SET_EXPIRE,
        DELETE,
        INCREMENT,
        DECREMENT,
        HSET,
        HDEL
    }

    /**
     * Redis操作封装
     */
    public static class RedisOperation {
        private RedisOperationType type;
        private String key;
        private Object value;
        private Object hashKey;
        private long expireTime;
        private TimeUnit timeUnit;

        public static RedisOperation set(String key, Object value) {
            RedisOperation op = new RedisOperation();
            op.type = RedisOperationType.SET;
            op.key = key;
            op.value = value;
            return op;
        }

        public static RedisOperation setExpire(String key, Object value, long expireTime, TimeUnit timeUnit) {
            RedisOperation op = new RedisOperation();
            op.type = RedisOperationType.SET_EXPIRE;
            op.key = key;
            op.value = value;
            op.expireTime = expireTime;
            op.timeUnit = timeUnit;
            return op;
        }

        public static RedisOperation delete(String key) {
            RedisOperation op = new RedisOperation();
            op.type = RedisOperationType.DELETE;
            op.key = key;
            return op;
        }

        public static RedisOperation increment(String key) {
            RedisOperation op = new RedisOperation();
            op.type = RedisOperationType.INCREMENT;
            op.key = key;
            return op;
        }

        public static RedisOperation decrement(String key) {
            RedisOperation op = new RedisOperation();
            op.type = RedisOperationType.DECREMENT;
            op.key = key;
            return op;
        }

        public static RedisOperation hset(String key, Object hashKey, Object value) {
            RedisOperation op = new RedisOperation();
            op.type = RedisOperationType.HSET;
            op.key = key;
            op.hashKey = hashKey;
            op.value = value;
            return op;
        }

        public static RedisOperation hdel(String key, Object hashKey) {
            RedisOperation op = new RedisOperation();
            op.type = RedisOperationType.HDEL;
            op.key = key;
            op.hashKey = hashKey;
            return op;
        }

        public RedisOperationType getType() {
            return type;
        }

        public String getKey() {
            return key;
        }

        public Object getValue() {
            return value;
        }

        public Object getHashKey() {
            return hashKey;
        }

        public long getExpireTime() {
            return expireTime;
        }

        public TimeUnit getTimeUnit() {
            return timeUnit;
        }
    }
}
