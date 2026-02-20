package com.seckill.service;

/**
 * 秒杀服务接口
 * 定义秒杀的核心业务方法
 * @author lvdaxianer
 * @date 2024
 */
public interface SeckillService {

    /**
     * 执行秒杀
     *
     * @param userId  用户ID
     * @param goodsId 商品ID
     * @return 订单ID
     */
    Long seckill(Long userId, Long goodsId);

    /**
     * 获取秒杀结果
     *
     * @param userId  用户ID
     * @param goodsId 商品ID
     * @return 订单ID或-1(失败)或0(排队中)
     */
    Long getSeckillResult(Long userId, Long goodsId);

    /**
     * 获取秒杀商品列表
     *
     * @return 秒杀商品列表
     */
    Object getSeckillGoodsList();

    /**
     * 获取商品详情
     *
     * @param goodsId 商品ID
     * @return 商品详情
     */
    Object getGoodsDetail(Long goodsId);

    /**
     * 初始化秒杀商品数据到Redis
     *
     * @param goodsId 商品ID
     */
    void initSeckillGoodsToRedis(Long goodsId);
}
