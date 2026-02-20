package com.seckill.repository;

import com.seckill.model.Order;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 订单Repository
 * @author lvdaxianer
 * @date 2024
 */
@Repository
public interface OrderRepository extends JpaRepository<Order, Long> {

    List<Order> findByGoodsId(Long goodsId);

    List<Order> findByStatusAndCreateDateBefore(Integer status, LocalDateTime createDate);
}
