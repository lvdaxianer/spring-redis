package com.seckill.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.stream.ObjectRecord;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.listener.PatternTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.data.redis.serializer.StringRedisSerializer;

/**
 * Redis Stream 消费者配置
 * 配置消息监听器容器，用于消费秒杀订单消息
 * @author lvdaxianer
 * @date 2024
 */
@Configuration
public class RedisStreamConfig {

    /**
     * 创建 Redis 消息监听器容器
     * 用于监听 Redis Stream 消息队列
     *
     * @param connectionFactory Redis连接工厂
     * @return 监听器容器
     */
    @Bean
    public RedisMessageListenerContainer redisMessageListenerContainer(
            org.springframework.data.redis.connection.RedisConnectionFactory connectionFactory) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        return container;
    }
}
