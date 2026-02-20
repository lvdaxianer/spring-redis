package com.seckill.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.StreamRecords;
import org.springframework.data.redis.core.RedisTemplate;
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
    private static final String DLQ_KEY = "mq:dlq:";

    // Stream消息队列key
    private static final String STREAM_KEY = "seckill:order:stream";
    private static final String GROUP_NAME = "seckill-group";

    @Autowired
    private RedisTemplate<String, Object> redisTemplate;

    /**
     * 发送秒杀消息到队列
     */
    public boolean sendSeckillMessage(Long userId, Long goodsId) {
        String queueKey = QUEUE_KEY + goodsId;
        String message = userId + ":" + goodsId + ":" + System.currentTimeMillis();
        
        try {
            Long size = redisTemplate.opsForList().rightPush(queueKey, message);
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
     */
    public String consumeMessage(Long goodsId, int timeout) {
        String queueKey = QUEUE_KEY + goodsId;
        
        try {
            Object message = redisTemplate.opsForList().leftPop(queueKey, timeout, TimeUnit.SECONDS);
            
            if (message != null) {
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
     */
    public void confirmMessage(Long goodsId, String message) {
        String processingKey = PROCESSING_KEY + goodsId;
        redisTemplate.opsForList().remove(processingKey, 1, message);
        logger.info("消息确认成功, goodsId: {}, message: {}", goodsId, message);
    }

    /**
     * 消息处理失败，发送到死信队列
     */
    public void sendToDeadLetterQueue(Long goodsId, String message, String reason) {
        String dlqKey = DLQ_KEY + goodsId;
        
        String dlqMessage = message + ":" + reason + ":" + System.currentTimeMillis();
        redisTemplate.opsForList().rightPush(dlqKey, dlqMessage);
        redisTemplate.expire(dlqKey, 7, TimeUnit.DAYS);
        
        String processingKey = PROCESSING_KEY + goodsId;
        redisTemplate.opsForList().remove(processingKey, 1, message);
        
        logger.warn("消息发送到死信队列, goodsId: {}, message: {}, reason: {}", 
                goodsId, message, reason);
    }

    /**
     * 获取队列长度
     */
    public long getQueueSize(Long goodsId) {
        String queueKey = QUEUE_KEY + goodsId;
        Long size = redisTemplate.opsForList().size(queueKey);
        return size != null ? size : 0;
    }

    /**
     * 发送订单创建消息（使用Stream）
     */
    public void sendOrderMessage(Long userId, Long goodsId, Long orderId, java.math.BigDecimal seckillPrice) {
        java.util.Map<String, Object> message = new java.util.HashMap<>();
        message.put("userId", userId);
        message.put("goodsId", goodsId);
        message.put("orderId", orderId);
        message.put("seckillPrice", seckillPrice.toString());
        message.put("timestamp", System.currentTimeMillis());
        
        redisTemplate.opsForStream().add(StreamRecords.newRecord()
                .in(STREAM_KEY)
                .ofMap(message));
        
        logger.info("订单消息已发送, orderId: {}", orderId);
    }

    /**
     * 使用Redis Pub/Sub发布消息
     */
    public void publish(String channel, String message) {
        redisTemplate.convertAndSend(channel, message);
        logger.info("消息发布成功, channel: {}, message: {}", channel, message);
    }

    /**
     * 延迟消息队列（使用Sorted Set实现）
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
     */
    public java.util.Set<Object> getExecutableDelayMessages() {
        String delayKey = "mq:delay:seckill";
        long now = System.currentTimeMillis();
        
        return redisTemplate.opsForZSet().rangeByScore(delayKey, 0, now);
    }
}
