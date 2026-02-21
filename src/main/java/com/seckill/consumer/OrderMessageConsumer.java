package com.seckill.consumer;

import com.seckill.model.Order;
import com.seckill.model.SeckillOrder;
import com.seckill.repository.OrderRepository;
import com.seckill.repository.SeckillOrderRepository;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.connection.stream.*;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * 订单消息消费者
 * 消费Redis Stream中的订单消息，异步创建MySQL订单
 * 支持消息补偿：失败消息进入死信队列，定期重试
 * @author lvdaxianer
 * @date 2024
 */
@Component
public class OrderMessageConsumer {

    private static final Logger logger = LoggerFactory.getLogger(OrderMessageConsumer.class);

    private static final String STREAM_KEY = "seckill:order:stream";
    private static final String GROUP_NAME = "seckill-group";
    private static final String CONSUMER_NAME = "order-consumer-1";
    private static final String DLQ_KEY = "seckill:order:dlq";

    @Autowired
    private RedisTemplate<String, Object> redisTemplate;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private SeckillOrderRepository seckillOrderRepository;

    @Autowired
    private org.springframework.data.redis.connection.RedisConnectionFactory connectionFactory;

    /**
     * 初始化消费者组并启动监听
     */
    @PostConstruct
    public void init() {
        try {
            createConsumerGroup();
            startConsumer();
            logger.info("订单消息消费者初始化完成");
        } catch (Exception e) {
            logger.warn("消费者组创建失败，可能是首次运行: {}", e.getMessage());
            // 尝试创建消费者组（Stream不存在时会抛异常）
            startConsumer();
        }
    }

    /**
     * 创建消费者组
     */
    private void createConsumerGroup() {
        try {
            redisTemplate.opsForStream().createGroup(STREAM_KEY, ReadOffset.from("0"), GROUP_NAME);
            logger.info("消费者组创建成功: {}", GROUP_NAME);
        } catch (Exception e) {
            // 消费者组已存在，忽略
            logger.debug("消费者组已存在: {}", e.getMessage());
        }
    }

    /**
     * 启动消费者线程，持续消费消息
     */
    private void startConsumer() {
        Thread consumerThread = new Thread(() -> {
            logger.info("订单消息消费者线程启动");
            while (!Thread.currentThread().isInterrupted()) {
                try {
                    List<MapRecord<String, Object, Object>> messages = readMessages();
                    if (messages != null && !messages.isEmpty()) {
                        for (MapRecord<String, Object, Object> message : messages) {
                            processMessage(message);
                        }
                    } else {
                        // 没有消息时短暂休眠，避免CPU空转
                        Thread.sleep(100);
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                } catch (Exception e) {
                    logger.error("消费消息异常: {}", e.getMessage(), e);
                    try {
                        Thread.sleep(1000);
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
            logger.info("订单消息消费者线程停止");
        }, "order-consumer-thread");
        consumerThread.setDaemon(true);
        consumerThread.start();
    }

    /**
     * 读取消息
     */
    private List<MapRecord<String, Object, Object>> readMessages() {
        try {
            return redisTemplate.opsForStream().read(
                    Consumer.from(GROUP_NAME, CONSUMER_NAME),
                    StreamReadOptions.empty().count(10).block(Duration.ofSeconds(2)),
                    StreamOffset.create(STREAM_KEY, ReadOffset.lastConsumed())
            );
        } catch (Exception e) {
            logger.debug("读取消息失败: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 处理消息
     */
    private void processMessage(MapRecord<String, Object, Object> message) {
        try {
            Map<Object, Object> data = message.getValue();
            
            Long userId = Long.valueOf(data.get("userId").toString());
            Long goodsId = Long.valueOf(data.get("goodsId").toString());
            Long orderId = Long.valueOf(data.get("orderId").toString());
            BigDecimal seckillPrice = new BigDecimal(data.get("seckillPrice").toString());

            logger.info("开始处理订单消息, orderId: {}, userId: {}, goodsId: {}", orderId, userId, goodsId);

            // 查询商品信息
            String goodsName = getGoodsName(goodsId);
            if (goodsName == null) {
                logger.error("商品信息不存在, goodsId: {}", goodsId);
                // 发送消息到死信队列
                sendToDLQ(message, "GOODS_NOT_FOUND");
                ackMessage(message);
                return;
            }

            // 创建订单
            Order order = new Order();
            order.setId(orderId);
            order.setUserId(userId);
            order.setGoodsId(goodsId);
            order.setGoodsName(goodsName);
            order.setGoodsCount(1);
            order.setGoodsPrice(seckillPrice);
            order.setOrderChannel(1);
            order.setStatus(0);
            order.setCreateDate(java.time.LocalDateTime.now());

            order = orderRepository.save(order);

            // 创建秒杀订单
            SeckillOrder seckillOrder = new SeckillOrder();
            seckillOrder.setUserId(userId);
            seckillOrder.setOrderId(orderId);
            seckillOrder.setGoodsId(goodsId);
            seckillOrder.setGoodsName(goodsName);
            seckillOrder.setGoodsCount(1);
            seckillOrder.setGoodsPrice(seckillPrice);
            seckillOrder.setCreateDate(java.time.LocalDateTime.now());

            seckillOrderRepository.save(seckillOrder);

            // 确认消息
            ackMessage(message);

            logger.info("订单创建成功, orderId: {}", orderId);

        } catch (Exception e) {
            logger.error("处理订单消息失败, messageId: {}, error: {}", message.getId(), e.getMessage(), e);
            // 发送消息到死信队列
            sendToDLQ(message, "PROCESS_FAILED");
            // 仍然确认消息，避免重复消费
            ackMessage(message);
        }
    }

    /**
     * 获取商品名称
     */
    private String getGoodsName(Long goodsId) {
        try {
            Object goods = redisTemplate.opsForValue().get("seckill:goods:" + goodsId);
            if (goods != null) {
                // 从缓存中获取商品信息
                // 这里简化处理，实际应该反序列化
                return "秒杀商品-" + goodsId;
            }
            return "秒杀商品-" + goodsId;
        } catch (Exception e) {
            return "秒杀商品-" + goodsId;
        }
    }

    /**
     * 确认消息
     */
    private void ackMessage(MapRecord<String, Object, Object> message) {
        try {
            redisTemplate.opsForStream().acknowledge(STREAM_KEY, GROUP_NAME, message.getId());
        } catch (Exception e) {
            logger.warn("确认消息失败: {}", e.getMessage());
        }
    }

    /**
     * 发送消息到死信队列
     */
    private void sendToDLQ(MapRecord<String, Object, Object> message, String reason) {
        try {
            Map<Object, Object> data = message.getValue();
            data.put("reason", reason);
            data.put("failedTime", System.currentTimeMillis());
            data.put("originalMessageId", message.getId());
            
            redisTemplate.opsForList().rightPush(DLQ_KEY, data);
            logger.warn("消息发送到死信队列, messageId: {}, reason: {}", message.getId(), reason);
        } catch (Exception e) {
            logger.error("发送消息到死信队列失败: {}", e.getMessage());
        }
    }
}
