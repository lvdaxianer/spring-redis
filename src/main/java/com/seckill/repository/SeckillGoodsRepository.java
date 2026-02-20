package com.seckill.repository;

import com.seckill.model.SeckillGoods;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 秒杀商品Repository
 * @author lvdaxianer
 * @date 2024
 */
@Repository
public interface SeckillGoodsRepository extends JpaRepository<SeckillGoods, Long> {

    @Query("SELECT sg FROM SeckillGoods sg WHERE sg.startTime <= :time AND sg.endTime >= :time AND sg.status = 1")
    List<SeckillGoods> findSeckillGoodsByTime(@Param("time") LocalDateTime time);

    @Query("SELECT sg FROM SeckillGoods sg WHERE sg.goodsId = :goodsId")
    SeckillGoods findByGoodsId(@Param("goodsId") Long goodsId);

    @Modifying
    @Query("UPDATE SeckillGoods sg SET sg.stockCount = sg.stockCount - 1 WHERE sg.goodsId = :goodsId AND sg.stockCount > 0")
    int decreaseStock(@Param("goodsId") Long goodsId);

    @Modifying
    @Query("DELETE FROM SeckillGoods sg WHERE sg.goodsId = :goodsId")
    void deleteByGoodsId(@Param("goodsId") Long goodsId);
}
