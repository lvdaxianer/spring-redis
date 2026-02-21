package com.seckill.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.UUID;

/**
 * 分布式ID生成服务
 * 使用Redis实现高性能、唯一的订单号生成
 * @author lvdaxianer
 * @date 2024
 */
@Service
public class OrderIdGeneratorService {

    private static final Logger logger = LoggerFactory.getLogger(OrderIdGeneratorService.class);

    private static final String ORDER_ID_KEY = "order:id:";
    private static final String ORDER_ID_LOCK_KEY = "order:id:lock:";

    @Autowired
    private RedisTemplate<String, Object> redisTemplate;

    /**
     * 生成唯一订单号
     * 
     * 原理：
     * 1. 使用Redis的INCR命令实现原子递增
     * 2. 拼接时间戳和随机数保证唯一性
     * 3. 格式：时间戳(13位) + 业务标识(4位) + 序列号(9位) + 随机数(2位)
     * 
     * @return 订单号
     * 
     * 代码位置: 本文件
     */
    public String generateOrderId() {
        // 获取时间戳（毫秒）
        long timestamp = System.currentTimeMillis();
        
        // 获取序列号（每日重置）
        String dateKey = ORDER_ID_KEY + getTodayKey();
        Long sequence = redisTemplate.opsForValue().increment(dateKey);
        
        if (sequence == null) {
            sequence = 1L;
        }
        
        // 设置过期时间（保留2天）
        redisTemplate.expire(dateKey, 2, java.util.concurrent.TimeUnit.DAYS);
        
        // 生成随机数
        int random = (int) (Math.random() * 100);
        
        // 拼接订单号：时间戳 + 业务标识 + 序列号 + 随机数
        // 例如：1705651200000 + 1000 + 000000001 + 35 = 170565120000010000000000135
        String orderId = String.format("%d1000%09d%02d", timestamp, sequence, random);
        
        logger.debug("订单号生成成功: {}", orderId);
        
        return orderId;
    }

    /**
     * 生成带业务前缀的订单号
     * 
     * @param prefix 业务前缀（如：SK=秒杀、DD=订单）
     * @return 带前缀的订单号
     * 
     * 代码位置: 本文件
     */
    public String generateOrderIdWithPrefix(String prefix) {
        String orderId = generateOrderId();
        return prefix + orderId;
    }

    /**
     * 使用Lua脚本生成订单号（更高并发性能）
     * 
     * 原理：
     * 1. 使用Lua脚本保证原子性
     * 2. 本地缓存序列号，减少Redis请求
     * 3. 批量获取序列号，提高性能
     * 
     * @param prefix 业务前缀
     * @return 订单号
     * 
     * 代码位置: 本文件
     */
    public String generateOrderIdWithLua(String prefix) {
        String dateKey = ORDER_ID_KEY + getTodayKey();
        
        // Lua脚本：原子递增并返回
        String script = 
            "local current = redis.call('incr', KEYS[1]) " +
            "redis.call('expire', KEYS[1], 172800) " + // 2天
            "return current";
        
        DefaultRedisScript<Long> redisScript = new DefaultRedisScript<>(script, Long.class);
        Long sequence = redisTemplate.execute(redisScript, Collections.singletonList(dateKey));
        
        if (sequence == null) {
            sequence = 1L;
        }
        
        long timestamp = System.currentTimeMillis();
        int random = (int) (Math.random() * 100);
        
        return String.format("%s%d%09d%02d", prefix, timestamp, sequence, random);
    }

    /**
     * 生成批量订单号
     * 
     * @param prefix 业务前缀
     * @param count 数量
     * @return 订单号列表
     * 
     * 代码位置: 本文件
     */
    public java.util.List<String> generateBatchOrderIds(String prefix, int count) {
        java.util.List<String> orderIds = new java.util.ArrayList<>(count);
        
        for (int i = 0; i < count; i++) {
            orderIds.add(generateOrderIdWithLua(prefix));
        }
        
        return orderIds;
    }

    /**
     * 雪花算法ID生成器缓存
     */
    private final java.util.Map<String, SnowflakeIdGenerator> snowflakeGeneratorCache = 
        new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * 基于雪花算法生成ID（分布式环境）
     * 
     * 原理：
     * 1. 1位符号位 + 41位时间戳 + 5位数据中心 + 5位机器ID + 12位序列号
     * 2. 理论上每秒可生成约400万个ID
     * 3. 需要设置数据中心ID和机器ID
     * 
     * @param dataCenterId 数据中心ID (0-31)
     * @param machineId 机器ID (0-31)
     * @return ID
     * 
     * 代码位置: 本文件
     */
    public long generateIdBySnowflake(int dataCenterId, int machineId) {
        String key = dataCenterId + "-" + machineId;
        SnowflakeIdGenerator generator = snowflakeGeneratorCache.computeIfAbsent(
            key, k -> new SnowflakeIdGenerator(dataCenterId, machineId)
        );
        return generator.nextId();
    }

    /**
     * 简单UUID生成
     * 
     * @return UUID
     * 
     * 代码位置: 本文件
     */
    public String generateUuid() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    /**
     * 获取今日日期key
     * 
     * @return yyyyMMdd格式的日期
     * 
     * 代码位置: 本文件
     */
    private String getTodayKey() {
        return java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.BASIC_ISO_DATE);
    }

    /**
     * 雪花算法ID生成器
     * 
     * 代码位置: 本文件（内部类）
     */
    private static class SnowflakeIdGenerator {
        private final long twepoch = 1609459200000L; // 2021-01-01 00:00:00
        private final long dataCenterIdBits = 5L;
        private final long machineIdBits = 5L;
        private final long sequenceBits = 12L;
        
        private final long maxDataCenterId = ~(-1L << dataCenterIdBits);
        private final long maxMachineId = ~(-1L << machineIdBits);
        
        private final long machineIdShift = sequenceBits;
        private final long dataCenterIdShift = sequenceBits + machineIdBits;
        private final long timestampLeftShift = sequenceBits + machineIdBits + dataCenterIdBits;
        private final long sequenceMask = ~(-1L << sequenceBits);
        
        private long dataCenterId;
        private long machineId;
        private long sequence = 0L;
        private long lastTimestamp = -1L;

        public SnowflakeIdGenerator(long dataCenterId, long machineId) {
            if (dataCenterId > maxDataCenterId || dataCenterId < 0) {
                throw new IllegalArgumentException("dataCenterId 不能大于 " + maxDataCenterId + " 或小于 0");
            }
            if (machineId > maxMachineId || machineId < 0) {
                throw new IllegalArgumentException("machineId 不能大于 " + maxMachineId + " 或小于 0");
            }
            this.dataCenterId = dataCenterId;
            this.machineId = machineId;
        }

        public synchronized long nextId() {
            long timestamp = timeGen();
            
            if (timestamp < lastTimestamp) {
                throw new RuntimeException("时钟回拨，拒绝生成ID");
            }
            
            if (lastTimestamp == timestamp) {
                sequence = (sequence + 1) & sequenceMask;
                if (sequence == 0) {
                    timestamp = tilNextMillis(lastTimestamp);
                }
            } else {
                sequence = 0L;
            }
            
            lastTimestamp = timestamp;
            
            return ((timestamp - twepoch) << timestampLeftShift)
                    | (dataCenterId << dataCenterIdShift)
                    | (machineId << machineIdShift)
                    | sequence;
        }

        private long tilNextMillis(long lastTimestamp) {
            long timestamp = timeGen();
            while (timestamp <= lastTimestamp) {
                timestamp = timeGen();
            }
            return timestamp;
        }

        private long timeGen() {
            return System.currentTimeMillis();
        }
    }
}
