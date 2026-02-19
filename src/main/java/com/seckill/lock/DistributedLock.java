package com.seckill.lock;

/**
 * 分布式锁接口
 * 提供基本的加锁和解锁操作
 * @author lvdaxianer
 * @date 2024
 */
public interface DistributedLock {

    /**
     * 尝试获取锁
     *
     * @param lockKey    锁的key
     * @param expireTime 锁的过期时间(毫秒)
     * @return 是否获取成功
     */
    boolean tryLock(String lockKey, long expireTime);

    /**
     * 尝试获取锁
     *
     * @param lockKey     锁的key
     * @param expireTime  锁的过期时间(毫秒)
     * @param waitTime    最大等待时间(毫秒)
     * @return 是否获取成功
     */
    boolean tryLock(String lockKey, long expireTime, long waitTime);

    /**
     * 释放锁
     *
     * @param lockKey 锁的key
     * @return 是否释放成功
     */
    boolean unlock(String lockKey);

    /**
     * 获取锁的值
     *
     * @param lockKey 锁的key
     * @return 锁的值
     */
    String getLockValue(String lockKey);
}
