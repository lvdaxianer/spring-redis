package com.seckill.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.stereotype.Service;

import java.util.concurrent.TimeUnit;

/**
 * 消息队列服务
 * 使用Redis实现消息队列，用于异步下单、削峰填谷
 * @author lvdaxianer
 * @date 2024
 */
@Service
public class MessageQueueService {

    private static final Logger logger = LoggerFactory.getLogger(MessageQueueService.class);

    private static final String QUEUE_KEY = "mq:seckill:queue:";
    private static final String PROCESSING_KEY = "mq:processing:";
    private static final String DLQ_KEY = "mq:dlq:"; // 死信队列

    @Autowired
    private RedisTemplate<String, Object> redisTemplate;

    /**
     * 发送秒杀消息到队列
     * 
     * 原理：使用Redis的List数据结构，LPUSH+RPOP实现消息队列
     * 特点：简单可靠，支持消息持久化
     * 
     * @param userId 用户ID
     * @param goodsId 商品ID
     * @return 是否发送成功
     * 
     * 代码位置: 本文件
     */
    public boolean sendSeckillMessage(Long userId, Long goodsId) {
        String queueKey = QUEUE_KEY + goodsId;
        String message = userId + ":" + goodsId + ":" + System.currentTimeMillis();
        
        try {
            // 使用List实现消息队列
            Long size = redisTemplate.opsForList().rightPush(queueKey, message);
            // 设置过期时间，防止队列堆积过多
            redisTemplate.expire(queueKey, 24, TimeUnit.HOURS);
            
            logger.info("消息入队成功, userId: {}, goodsId: {}, queueSize: {}", 
                    userId, goodsId, size);
            return true;
        } catch (Exception e) {
            logger.error("消息入队失败, userId: {}, goodsId: {}", userId, goodsId, e);
            return false;
        }
    }

    /**
     * 消费秒杀消息
     * 
     * 原理：使用BLPOP阻塞读取消息，实现消息拉取
     * 注意：需要配合多消费者或消息处理
     * 
     * @param goodsId 商品ID
     * @param timeout 超时时间（秒）
     * @return 消息内容
     * 
     * 代码位置: 本文件
     */
    public String consumeMessage(Long goodsId, int timeout) {
        String queueKey = QUEUE_KEY + goodsId;
        
        try {
            // 阻塞读取消息
            Object message = redisTemplate.opsForList().leftPop(queueKey, timeout, TimeUnit.SECONDS);
            
            if (message != null) {
                // 将消息移到处理中队列
                String processingKey = PROCESSING_KEY + goodsId;
                redisTemplate.opsForList().rightPush(processingKey, message);
                redisTemplate.expire(processingKey, 1, TimeUnit.HOURS);
                
                return message.toString();
            }
            return null;
        } catch (Exception e) {
            logger.error("消息消费失败, goodsId: {}", goodsId, e);
            return null;
        }
    }

    /**
     * 确认消息处理成功
     * 
     * @param goodsId 商品ID
     * @param message 消息内容
     * 
     * 代码位置: 本文件
     */
    public void confirmMessage(Long goodsId, String message) {
        String processingKey = PROCESSING_KEY + goodsId;
        redisTemplate.opsForList().remove(processingKey, 1, message);
        logger.info("消息确认成功, goodsId: {}, message: {}", goodsId, message);
    }

    /**
     * 消息处理失败，发送到死信队列
     * 
     * @param goodsId 商品ID
     * @param message 消息内容
     * @param reason 失败原因
     * 
     * 代码位置: 本文件
     */
    public void sendToDeadLetterQueue(Long goodsId, String message, String reason) {
        String dlqKey = DLQ_KEY + goodsId;
        
        String dlqMessage = message + ":" + reason + ":" + System.currentTimeMillis();
        redisTemplate.opsForList().rightPush(dlqKey, dlqMessage);
        redisTemplate.expire(dlqKey, 7, TimeUnit.DAYS); // 保留7天
        
        // 从处理队列中移除
        String processingKey = PROCESSING_KEY + goodsId;
        redisTemplate.opsForList().remove(processingKey, 1, message);
        
        logger.warn("消息发送到死信队列, goodsId: {}, message: {}, reason: {}", 
                goodsId, message, reason);
    }

    /**
     * 获取队列长度
     * 
     * @param goodsId 商品ID
     * @return 队列长度
     * 
     * 代码位置: 本文件
     */
    public long getQueueSize(Long goodsId) {
        String queueKey = QUEUE_KEY + goodsId;
        Long size = redisTemplate.opsForList().size(queueKey);
        return size != null ? size : 0;
    }

    /**
     * 使用Redis Pub/Sub发布消息
     * 
     * 原理：发布-订阅模式，实时推送消息
     * 适用场景：实时通知、广播
     * 
     * @param channel 频道
     * @param message 消息内容
     * 
     * 代码位置: 本文件
     */
    public void publish(String channel, String message) {
        redisTemplate.convertAndSend(channel, message);
        logger.info("消息发布成功, channel: {}, message: {}", channel, message);
    }

    /**
     * 延迟消息队列（使用Sorted Set实现）
     * 
     * 原理：使用Redis的Sorted Set，score为延迟时间戳
     * 定时扫描到达时间的消息进行处理
     * 
     * @param message 消息内容
     * @param delayMs 延迟时间（毫秒）
     * 
     * 代码位置: 本文件
     */
    public void sendDelayMessage(String message, long delayMs) {
        String delayKey = "mq:delay:seckill";
        long executeTime = System.currentTimeMillis() + delayMs;
        
        redisTemplate.opsForZSet().add(delayKey, message, executeTime);
        redisTemplate.expire(delayKey, 24, TimeUnit.HOURS);
        
        logger.info("延迟消息发送成功, message: {}, executeTime: {}", message, executeTime);
    }

    /**
     * 获取可执行的延迟消息
     * 
     * @return 可执行的消息列表
     * 
     * 代码位置: 本文件
     */
    public java.util.Set<Object> getExecutableDelayMessages() {
        String delayKey = "mq:delay:seckill";
        long now = System.currentTimeMillis();
        
        return redisTemplate.opsForZSet().rangeByScore(delayKey, 0, now);
    }
}
