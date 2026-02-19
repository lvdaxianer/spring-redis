package com.seckill.service;

import com.seckill.model.SeckillGoods;
import com.seckill.repository.SeckillGoodsRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.SessionCallback;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 缓存预热服务
 * 在秒杀开始前将热点数据加载到Redis
 * @author lvdaxianer
 * @date 2024
 */
@Service
@EnableScheduling
public class CachePreheatService {

    private static final Logger logger = LoggerFactory.getLogger(CachePreheatService.class);

    private static final String SECKILL_GOODS_KEY = "seckill:goods:";
    private static final String SECKILL_STOCK_KEY = "seckill:stock:";
    private static final long SECKILL_EXPIRE_TIME = 3600;

    @Autowired
    private SeckillGoodsRepository seckillGoodsRepository;

    @Autowired
    private RedisTemplate<String, Object> redisTemplate;

    /**
     * 定时预热缓存 - 每5分钟执行一次
     * 将即将开始和正在进行的秒杀商品预热到Redis
     */
    @Scheduled(fixedRate = 5 * 60 * 1000)
    public void preheatCache() {
        logger.info("开始缓存预热...");
        
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime startTime = now.minusHours(1);
        LocalDateTime endTime = now.plusHours(2);

        List<SeckillGoods> goodsList = seckillGoodsRepository.findAll();
        
        int preheatCount = 0;
        for (SeckillGoods goods : goodsList) {
            if (goods.getStartTime().isBefore(endTime) && goods.getEndTime().isAfter(startTime)) {
                preheatGoods(goods);
                preheatCount++;
            }
        }
        
        logger.info("缓存预热完成，共预热 {} 个商品", preheatCount);
    }

    /**
     * 预热单个商品到Redis
     */
    public void preheatGoods(SeckillGoods goods) {
        String goodsKey = SECKILL_GOODS_KEY + goods.getGoodsId();
        String stockKey = SECKILL_STOCK_KEY + goods.getGoodsId();

        // 随机过期时间，防止缓存雪崩
        long expireTime = SECKILL_EXPIRE_TIME + (long) (Math.random() * 300);

        // 使用管道批量操作，减少网络开销
        redisTemplate.executePipelined(new SessionCallback<Object>() {
            @Override
            @SuppressWarnings("unchecked")
            public Object execute(RedisOperations operations) throws DataAccessException {
                operations.opsForValue().set(goodsKey, goods, expireTime, TimeUnit.SECONDS);
                operations.opsForValue().set(stockKey, goods.getStockCount(), expireTime, TimeUnit.SECONDS);
                return null;
            }
        });

        logger.info("商品预热成功, goodsId: {}, stock: {}", goods.getGoodsId(), goods.getStockCount());
    }

    /**
     * 手动触发缓存预热
     */
    public void manualPreheat(Long goodsId) {
        SeckillGoods goods = seckillGoodsRepository.findByGoodsId(goodsId);
        if (goods != null) {
            preheatGoods(goods);
        }
    }

    /**
     * 清空秒杀缓存
     */
    public void clearCache(Long goodsId) {
        String goodsKey = SECKILL_GOODS_KEY + goodsId;
        String stockKey = SECKILL_STOCK_KEY + goodsId;
        
        redisTemplate.delete(goodsKey);
        redisTemplate.delete(stockKey);
        
        logger.info("缓存已清空, goodsId: {}", goodsId);
    }
}
