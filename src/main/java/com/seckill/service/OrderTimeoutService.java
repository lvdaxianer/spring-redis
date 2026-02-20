package com.seckill.service;

import com.seckill.model.Order;
import com.seckill.repository.OrderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 订单超时处理服务
 * 处理订单超时未支付的情况，自动释放库存
 * @author lvdaxianer
 * @date 2024
 */
@Service
public class OrderTimeoutService {

    private static final Logger logger = LoggerFactory.getLogger(OrderTimeoutService.class);

    private static final String ORDER_TIMEOUT_KEY = "seckill:order:timeout:";

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private RedisTemplate<String, Object> redisTemplate;

    @Autowired
    private LuaScriptService luaScriptService;

    /**
     * 订单超时时间（分钟）
     */
    private static final int ORDER_TIMEOUT_MINUTES = 15;

    /**
     * 定时检查超时订单（每分钟执行一次）
     */
    @Scheduled(fixedRate = 60000)
    public void checkTimeoutOrders() {
        logger.info("开始检查超时订单...");
        
        LocalDateTime timeoutTime = LocalDateTime.now().minusMinutes(ORDER_TIMEOUT_MINUTES);
        List<Order> timeoutOrders = orderRepository.findByStatusAndCreateDateBefore(0, timeoutTime);
        
        int releasedCount = 0;
        for (Order order : timeoutOrders) {
            try {
                // 释放库存
                releaseStock(order.getGoodsId());
                
                // 删除用户订单标记
                luaScriptService.rollbackUserOrder(order.getUserId(), order.getGoodsId());
                
                // 标记订单为已取消
                order.setStatus(3); // 3表示已取消
                orderRepository.save(order);
                
                releasedCount++;
                logger.info("订单超时已处理, orderId: {}, goodsId: {}", order.getId(), order.getGoodsId());
            } catch (Exception e) {
                logger.error("处理超时订单失败, orderId: {}", order.getId(), e);
            }
        }
        
        logger.info("超时订单处理完成, 共处理: {} 个", releasedCount);
    }

    /**
     * 释放库存
     */
    public void releaseStock(Long goodsId) {
        luaScriptService.rollbackStock(goodsId);
        logger.info("已释放库存, goodsId: {}", goodsId);
    }

    /**
     * 手动取消订单并释放库存
     */
    public boolean cancelOrder(Long orderId) {
        Order order = orderRepository.findById(orderId).orElse(null);
        if (order == null) {
            return false;
        }
        
        if (order.getStatus() != 0) {
            logger.warn("订单状态不允许取消, orderId: {}, status: {}", orderId, order.getStatus());
            return false;
        }
        
        try {
            releaseStock(order.getGoodsId());
            luaScriptService.rollbackUserOrder(order.getUserId(), order.getGoodsId());
            
            order.setStatus(3);
            orderRepository.save(order);
            
            logger.info("订单已取消并释放库存, orderId: {}", orderId);
            return true;
        } catch (Exception e) {
            logger.error("取消订单失败, orderId: {}", orderId, e);
            return false;
        }
    }
}
