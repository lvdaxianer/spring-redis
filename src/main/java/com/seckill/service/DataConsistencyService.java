package com.seckill.service;

import com.seckill.model.Order;
import com.seckill.model.SeckillGoods;
import com.seckill.model.SeckillOrder;
import com.seckill.repository.OrderRepository;
import com.seckill.repository.SeckillGoodsRepository;
import com.seckill.repository.SeckillOrderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 数据一致性对账服务
 * 定期同步Redis和MySQL的数据，确保一致性
 * @author lvdaxianer
 * @date 2024
 */
@Service
public class DataConsistencyService {

    private static final Logger logger = LoggerFactory.getLogger(DataConsistencyService.class);

    private static final String SECKILL_STOCK_KEY = "seckill:stock:";
    private static final String SECKILL_GOODS_KEY = "seckill:goods:";

    @Autowired
    private RedisTemplate<String, Object> redisTemplate;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private SeckillGoodsRepository seckillGoodsRepository;

    @Autowired
    private SeckillOrderRepository seckillOrderRepository;

    /**
     * 定时对账（每5分钟执行一次）
     */
    @Scheduled(fixedRate = 300000)
    public void checkDataConsistency() {
        logger.info("开始数据一致性对账...");
        
        int fixCount = 0;
        
        try {
            // 1. 检查Redis库存与实际订单数量是否一致
            fixCount += checkAndFixStockConsistency();
            
            // 2. 检查Redis用户订单标记与数据库是否一致
            fixCount += checkAndFixUserOrderConsistency();
            
            // 3. 检查商品库存是否需要同步到Redis
            fixCount += syncGoodsToRedis();
            
        } catch (Exception e) {
            logger.error("数据一致性对账异常: {}", e.getMessage(), e);
        }
        
        logger.info("数据一致性对账完成, 修复问题数: {}", fixCount);
    }

    /**
     * 检查并修复库存一致性
     * Redis库存 = 初始库存 - 订单数量
     */
    private int checkAndFixStockConsistency() {
        int fixCount = 0;
        
        List<SeckillGoods> allGoods = seckillGoodsRepository.findAll();
        
        for (SeckillGoods goods : allGoods) {
            Long goodsId = goods.getGoodsId();
            
            // 从Redis获取当前库存
            String stockKey = SECKILL_STOCK_KEY + goodsId;
            Object redisStockObj = redisTemplate.opsForValue().get(stockKey);
            
            if (redisStockObj == null) {
                continue;
            }
            
            int redisStock = Integer.parseInt(redisStockObj.toString());
            
            // 从数据库统计实际订单数量
            List<Order> orders = orderRepository.findByGoodsId(goodsId);
            int orderCount = orders.size();
            
            // 计算应该的库存
            int expectedStock = goods.getStockCount() - orderCount;
            
            // 比较并修复
            if (redisStock != expectedStock) {
                logger.warn("发现库存不一致, goodsId: {}, Redis库存: {}, 实际库存: {}, 订单数: {}", 
                        goodsId, redisStock, expectedStock, orderCount);
                
                // 修复Redis库存
                redisTemplate.opsForValue().set(stockKey, expectedStock);
                fixCount++;
            }
        }
        
        return fixCount;
    }

    /**
     * 检查并修复用户订单一致性
     * Redis用户标记 vs 数据库秒杀订单
     */
    private int checkAndFixUserOrderConsistency() {
        int fixCount = 0;
        
        List<SeckillOrder> allSeckillOrders = seckillOrderRepository.findAll();
        
        for (SeckillOrder seckillOrder : allSeckillOrders) {
            Long userId = seckillOrder.getUserId();
            Long goodsId = seckillOrder.getGoodsId();
            
            // 检查Redis中是否存在用户订单标记
            String userKey = "seckill:user:" + userId + ":" + goodsId;
            Boolean exists = redisTemplate.hasKey(userKey);
            
            if (!Boolean.TRUE.equals(exists)) {
                // Redis中标记丢失，需要重新设置
                redisTemplate.opsForValue().set(userKey, seckillOrder.getOrderId(), 3600L);
                logger.warn("发现用户订单标记丢失，已修复: userId: {}, goodsId: {}", userId, goodsId);
                fixCount++;
            }
        }
        
        return fixCount;
    }

    /**
     * 同步商品数据到Redis
     */
    private int syncGoodsToRedis() {
        int fixCount = 0;
        
        List<SeckillGoods> allGoods = seckillGoodsRepository.findAll();
        
        for (SeckillGoods goods : allGoods) {
            Long goodsId = goods.getGoodsId();
            
            // 检查Redis中是否存在商品信息
            String goodsKey = SECKILL_GOODS_KEY + goodsId;
            Object redisGoods = redisTemplate.opsForValue().get(goodsKey);
            
            if (redisGoods == null) {
                // 需要重新加载到Redis
                String stockKey = SECKILL_STOCK_KEY + goodsId;
                redisTemplate.opsForValue().set(goodsKey, goods, 3600L);
                redisTemplate.opsForValue().set(stockKey, goods.getStockCount(), 3600L);
                
                logger.warn("商品未在Redis缓存，已同步: goodsId: {}", goodsId);
                fixCount++;
            }
        }
        
        return fixCount;
    }

    /**
     * 手动触发全量对账
     */
    public String manualCheck() {
        logger.info("手动触发全量对账...");
        
        StringBuilder result = new StringBuilder();
        result.append("=== 数据一致性检查报告 ===\n");
        
        int stockFix = checkAndFixStockConsistency();
        result.append("库存一致性修复: ").append(stockFix).append(" 个\n");
        
        int userOrderFix = checkAndFixUserOrderConsistency();
        result.append("用户订单标记修复: ").append(userOrderFix).append(" 个\n");
        
        int syncFix = syncGoodsToRedis();
        result.append("商品同步修复: ").append(syncFix).append(" 个\n");
        
        result.append("总计修复: ").append(stockFix + userOrderFix + syncFix).append(" 个\n");
        
        return result.toString();
    }
}
