package com.seckill.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.stereotype.Service;

import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * 排行榜服务
 * 使用Redis ZSet实现秒杀排行榜、商品销量排行等功能
 * @author lvdaxianer
 * @date 2024
 */
@Service
public class RankingService {

    private static final Logger logger = LoggerFactory.getLogger(RankingService.class);

    private static final String GOODS_RANKING_KEY = "ranking:goods:";
    private static final String USER_RANKING_KEY = "ranking:user:";

    @Autowired
    private RedisTemplate<String, Object> redisTemplate;

    /**
     * 更新商品销量排行
     * 
     * 原理：使用Redis的ZSet（有序集合），根据score（销量）排序
     * ZSet特点：每个元素都有分数，按分数排序，支持快速查找
     * 
     * @param goodsId 商品ID
     * @param increment 销量增量
     * 
     * 代码位置: 本文件
     */
    public void incrementGoodsSales(Long goodsId, double increment) {
        String rankingKey = GOODS_RANKING_KEY + "sales";
        redisTemplate.opsForZSet().incrementScore(rankingKey, goodsId.toString(), increment);
        
        logger.debug("商品销量更新, goodsId: {}, increment: {}", goodsId, increment);
    }

    /**
     * 获取商品销量排行榜
     * 
     * @param goodsIdList 商品ID列表（可选，为空则返回所有）
     * @param start 起始位置
     * @param end 结束位置
     * @return 排行榜结果
     * 
     * 代码位置: 本文件
     */
    public Set<ZSetOperations.TypedTuple<Object>> getGoodsSalesRanking(
            java.util.List<Long> goodsIdList, int start, int end) {
        
        String rankingKey = GOODS_RANKING_KEY + "sales";
        
        if (goodsIdList != null && !goodsIdList.isEmpty()) {
            // 只获取指定商品的排行
            Set<ZSetOperations.TypedTuple<Object>> result = new java.util.HashSet<>();
            for (Long goodsId : goodsIdList) {
                Double score = redisTemplate.opsForZSet().score(rankingKey, goodsId.toString());
                if (score != null) {
                    result.add(new org.springframework.data.redis.core.DefaultTypedTuple<>(
                            goodsId.toString(), score));
                }
            }
            return result;
        }
        
        // 获取所有商品的排行
        return redisTemplate.opsForZSet().reverseRangeWithScores(rankingKey, start, end);
    }

    /**
     * 获取商品销量排名
     * 
     * @param goodsId 商品ID
     * @return 排名（从1开始）
     * 
     * 代码位置: 本文件
     */
    public Long getGoodsSalesRank(Long goodsId) {
        String rankingKey = GOODS_RANKING_KEY + "sales";
        Long rank = redisTemplate.opsForZSet().reverseRank(rankingKey, goodsId.toString());
        return rank != null ? rank + 1 : null;
    }

    /**
     * 记录用户购买记录（用于实时排行榜）
     * 
     * 原理：使用ZSet记录用户的购买时间，作为score
     * 可以查询某个时间段的购买记录
     * 
     * @param userId 用户ID
     * @param goodsId 商品ID
     * @param timestamp 时间戳
     * 
     * 代码位置: 本文件
     */
    public void recordUserPurchase(Long userId, Long goodsId, long timestamp) {
        String rankingKey = USER_RANKING_KEY + "purchase:" + goodsId;
        
        // 使用ZSet记录，score为时间戳
        redisTemplate.opsForZSet().add(rankingKey, userId.toString(), timestamp);
        // 设置过期时间（活动结束后保留7天）
        redisTemplate.expire(rankingKey, 7, TimeUnit.DAYS);
        
        logger.debug("用户购买记录已记录, userId: {}, goodsId: {}", userId, goodsId);
    }

    /**
     * 获取实时秒杀榜单（前N名）
     * 
     * @param limit 返回数量
     * @return 榜单列表（用户ID列表）
     * 
     * 代码位置: 本文件
     */
    public Set<Object> getSeckillTopList(int limit) {
        String rankingKey = GOODS_RANKING_KEY + "sales";
        return redisTemplate.opsForZSet().reverseRange(rankingKey, 0, limit - 1);
    }

    /**
     * 获取用户的排名
     * 
     * @param userId 用户ID
     * @param goodsId 商品ID（可选）
     * @return 排名
     * 
     * 代码位置: 本文件
     */
    public Long getUserRank(Long userId, Long goodsId) {
        String rankingKey = goodsId != null 
                ? USER_RANKING_KEY + "purchase:" + goodsId
                : USER_RANKING_KEY + "all";
        
        Long rank = redisTemplate.opsForZSet().reverseRank(rankingKey, userId.toString());
        return rank != null ? rank + 1 : null;
    }

    /**
     * 获取排行榜总数
     * 
     * @return 排行榜中的元素数量
     * 
     * 代码位置: 本文件
     */
    public Long getRankingCount() {
        String rankingKey = GOODS_RANKING_KEY + "sales";
        Long count = redisTemplate.opsForZSet().zCard(rankingKey);
        return count != null ? count : 0;
    }

    /**
     * 清除排行榜数据
     * 
     * @param goodsId 商品ID（可选，为空则清除所有）
     * 
     * 代码位置: 本文件
     */
    public void clearRanking(Long goodsId) {
        if (goodsId != null) {
            String rankingKey = GOODS_RANKING_KEY + "sales";
            redisTemplate.opsForZSet().remove(rankingKey, goodsId.toString());
        } else {
            // 清除所有排行榜
            Set<String> keys = redisTemplate.keys("ranking:*");
            if (keys != null && !keys.isEmpty()) {
                redisTemplate.delete(keys);
            }
        }
        logger.info("排行榜数据已清除, goodsId: {}", goodsId);
    }

    /**
     * 获取指定分数范围的元素
     * 
     * @param minScore 最小分数
     * @param maxScore 最大分数
     * @return 元素集合
     * 
     * 代码位置: 本文件
     */
    public Set<Object> getByScoreRange(double minScore, double maxScore) {
        String rankingKey = GOODS_RANKING_KEY + "sales";
        return redisTemplate.opsForZSet().rangeByScore(rankingKey, minScore, maxScore);
    }

    /**
     * 获取用户的分数（销量）
     * 
     * @param goodsId 商品ID
     * @return 销量
     * 
     * 代码位置: 本文件
     */
    public Double getUserScore(Long goodsId) {
        String rankingKey = GOODS_RANKING_KEY + "sales";
        return redisTemplate.opsForZSet().score(rankingKey, goodsId.toString());
    }
}
