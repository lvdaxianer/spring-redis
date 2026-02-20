package com.seckill.repository;

import com.seckill.model.SeckillOrder;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * 秒杀订单Repository
 * 用于实现一人一单功能
 * @author lvdaxianer
 * @date 2024
 */
@Repository
public interface SeckillOrderRepository extends JpaRepository<SeckillOrder, Long> {

    @Query("SELECT so FROM SeckillOrder so WHERE so.userId = :userId AND so.goodsId = :goodsId")
    SeckillOrder findByUserIdAndGoodsId(@Param("userId") Long userId, @Param("goodsId") Long goodsId);

    @Query("SELECT COUNT(so) FROM SeckillOrder so WHERE so.userId = :userId AND so.goodsId = :goodsId")
    int countByUserIdAndGoodsId(@Param("userId") Long userId, @Param("goodsId") Long goodsId);

    @Modifying
    @Query("DELETE FROM SeckillOrder so WHERE so.goodsId = :goodsId")
    void deleteByGoodsId(@Param("goodsId") Long goodsId);
}
