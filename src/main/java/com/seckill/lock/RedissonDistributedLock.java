package com.seckill.lock;

import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.redisson.client.RedisConnection;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Redisson分布式锁实现
 * 基于Redisson客户端实现分布式锁
 * @author lvdaxianer
 * @date 2024
 */
@Component
public class RedissonDistributedLock implements DistributedLock {

    private static final String LOCK_PREFIX = "lock:";
    private final RedissonClient redissonClient;

    public RedissonDistributedLock(RedissonClient redissonClient) {
        this.redissonClient = redissonClient;
    }

    @Override
    public boolean tryLock(String lockKey, long expireTime) {
        return tryLock(lockKey, expireTime, 0);
    }

    @Override
    public boolean tryLock(String lockKey, long expireTime, long waitTime) {
        String fullKey = LOCK_PREFIX + lockKey;
        RLock lock = redissonClient.getLock(fullKey);

        try {
            boolean acquired = lock.tryLock(waitTime, expireTime, TimeUnit.MILLISECONDS);
            return acquired;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    @Override
    public boolean unlock(String lockKey) {
        String fullKey = LOCK_PREFIX + lockKey;
        RLock lock = redissonClient.getLock(fullKey);

        if (lock.isHeldByCurrentThread()) {
            lock.unlock();
            return true;
        }
        return false;
    }

    @Override
    public String getLockValue(String lockKey) {
        String fullKey = LOCK_PREFIX + lockKey;
        RLock lock = redissonClient.getLock(fullKey);
        return lock.getName();
    }
}
