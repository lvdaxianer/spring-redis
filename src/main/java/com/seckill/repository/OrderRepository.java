package com.seckill.repository;

import com.seckill.model.Order;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * 订单Repository
 * @author lvdaxianer
 * @date 2024
 */
@Repository
public interface OrderRepository extends JpaRepository<Order, Long> {

    @Modifying
    @Query("DELETE FROM Order o WHERE o.goodsId = :goodsId")
    void deleteByGoodsId(@Param("goodsId") Long goodsId);
}
