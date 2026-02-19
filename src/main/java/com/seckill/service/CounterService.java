package com.seckill.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.TimeUnit;

/**
 * 计数器服务
 * 用于统计秒杀活动的各种计数：PV、UV、抢购次数、成功率等
 * @author lvdaxianer
 * @date 2024
 */
@Service
public class CounterService {

    private static final Logger logger = LoggerFactory.getLogger(CounterService.class);

    private static final String PV_KEY = "counter:pv:";
    private static final String UV_KEY = "counter:uv:";
    private static final String ORDER_KEY = "counter:order:";
    private static final String SUCCESS_KEY = "counter:success:";
    private static final String GOODS_KEY = "counter:goods:";

    @Autowired
    private RedisTemplate<String, Object> redisTemplate;

    /**
     * 记录页面PV（访问次数）
     * 
     * 原理：使用Redis的INCR命令进行原子递增
     * 
     * @param pageId 页面ID
     * @return 当前PV
     * 
     * 代码位置: 本文件
     */
    public long incrementPv(String pageId) {
        String key = PV_KEY + pageId + ":" + getTodayKey();
        Long count = redisTemplate.opsForValue().increment(key);
        redisTemplate.expire(key, 7, TimeUnit.DAYS); // 保留7天
        return count != null ? count : 0;
    }

    /**
     * 获取页面PV
     * 
     * @param pageId 页面ID
     * @return PV数量
     * 
     * 代码位置: 本文件
     */
    public long getPv(String pageId) {
        String key = PV_KEY + pageId + ":" + getTodayKey();
        Object value = redisTemplate.opsForValue().get(key);
        return value != null ? Long.parseLong(value.toString()) : 0;
    }

    /**
     * 记录UV（独立访客数）
     * 
     * 原理：使用Redis的SET集合存储用户ID，自动去重
     * 
     * @param userId 用户ID
     * @param pageId 页面ID
     * @return 当前UV
     * 
     * 代码位置: 本文件
     */
    public long addUv(Long userId, String pageId) {
        String key = UV_KEY + pageId + ":" + getTodayKey();
        Long count = redisTemplate.opsForSet().add(key, userId.toString());
        redisTemplate.expire(key, 7, TimeUnit.DAYS);
        return count != null ? count : 0;
    }

    /**
     * 获取页面UV
     * 
     * @param pageId 页面ID
     * @return UV数量
     * 
     * 代码位置: 本文件
     */
    public long getUv(String pageId) {
        String key = UV_KEY + pageId + ":" + getTodayKey();
        Long count = redisTemplate.opsForSet().size(key);
        return count != null ? count : 0;
    }

    /**
     * 记录秒杀订单数
     * 
     * 原理：使用Redis的INCR命令进行原子递增
     * 
     * @param goodsId 商品ID
     * @return 订单数
     * 
     * 代码位置: 本文件
     */
    public long incrementOrderCount(Long goodsId) {
        String key = ORDER_KEY + goodsId + ":" + getTodayKey();
        Long count = redisTemplate.opsForValue().increment(key);
        redisTemplate.expire(key, 7, TimeUnit.DAYS);
        return count != null ? count : 0;
    }

    /**
     * 记录秒杀成功数
     * 
     * @param goodsId 商品ID
     * @return 成功数
     * 
     * 代码位置: 本文件
     */
    public long incrementSuccessCount(Long goodsId) {
        String key = SUCCESS_KEY + goodsId + ":" + getTodayKey();
        Long count = redisTemplate.opsForValue().increment(key);
        redisTemplate.expire(key, 7, TimeUnit.DAYS);
        return count != null ? count : 0;
    }

    /**
     * 获取秒杀成功率
     * 
     * @param goodsId 商品ID
     * @return 成功率（百分比）
     * 
     * 代码位置: 本文件
     */
    public double getSuccessRate(Long goodsId) {
        String orderKey = ORDER_KEY + goodsId + ":" + getTodayKey();
        String successKey = SUCCESS_KEY + goodsId + ":" + getTodayKey();
        
        Object orderObj = redisTemplate.opsForValue().get(orderKey);
        Object successObj = redisTemplate.opsForValue().get(successKey);
        
        long orderCount = orderObj != null ? Long.parseLong(orderObj.toString()) : 0;
        long successCount = successObj != null ? Long.parseLong(successObj.toString()) : 0;
        
        if (orderCount == 0) {
            return 0.0;
        }
        
        return (double) successCount / orderCount * 100;
    }

    /**
     * 记录商品点击次数
     * 
     * @param goodsId 商品ID
     * @return 点击次数
     * 
     * 代码位置: 本文件
     */
    public long incrementGoodsClick(Long goodsId) {
        String key = GOODS_KEY + goodsId + ":" + getTodayKey();
        Long count = redisTemplate.opsForValue().increment(key);
        redisTemplate.expire(key, 30, TimeUnit.DAYS);
        return count != null ? count : 0;
    }

    /**
     * 获取商品点击次数
     * 
     * @param goodsId 商品ID
     * @return 点击次数
     * 
     * 代码位置: 本文件
     */
    public long getGoodsClick(Long goodsId) {
        String key = GOODS_KEY + goodsId + ":" + getTodayKey();
        Object value = redisTemplate.opsForValue().get(key);
        return value != null ? Long.parseLong(value.toString()) : 0;
    }

    /**
     * 获取今日时间key
     * 
     * @return yyyyMMdd格式的日期
     * 
     * 代码位置: 本文件
     */
    private String getTodayKey() {
        return LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);
    }

    /**
     * 获取实时在线人数（基于HyperLogLog）
     * 
     * 原理：使用Redis的HyperLogLog数据结构，可以低成本统计大量数据的基数
     * 特点：占用内存极小（12KB），允许少量误差
     * 
     * @param activityId 活动ID
     * @return 在线人数估算
     * 
     * 代码位置: 本文件
     */
    public long getOnlineCount(String activityId) {
        String key = "online:" + activityId;
        Long count = redisTemplate.opsForHyperLogLog().size(key);
        return count != null ? count : 0;
    }

    /**
     * 添加在线用户
     * 
     * @param activityId 活动ID
     * @param userId 用户ID
     * 
     * 代码位置: 本文件
     */
    public void addOnlineUser(String activityId, Long userId) {
        String key = "online:" + activityId;
        redisTemplate.opsForHyperLogLog().add(key, userId.toString());
    }

    /**
     * 获取今日所有统计
     * 
     * @param goodsId 商品ID
     * @return 统计信息
     * 
     * 代码位置: 本文件
     */
    public CounterStat getTodayStat(Long goodsId) {
        return new CounterStat(
            getPv("seckill:" + goodsId),
            getUv("seckill:" + goodsId),
            getGoodsClick(goodsId),
            getTodayKey()
        );
    }

    /**
     * 计数器统计结果
     */
    public static class CounterStat {
        private long pv;
        private long uv;
        private long clickCount;
        private String date;

        public CounterStat(long pv, long uv, long clickCount, String date) {
            this.pv = pv;
            this.uv = uv;
            this.clickCount = clickCount;
            this.date = date;
        }

        public long getPv() { return pv; }
        public long getUv() { return uv; }
        public long getClickCount() { return clickCount; }
        public String getDate() { return date; }
    }
}
