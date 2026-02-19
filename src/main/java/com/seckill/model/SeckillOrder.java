package com.seckill.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 秒杀订单实体类
 * 用于实现一人一单功能
 * @author lvdaxianer
 * @date 2024
 */
@Entity
@Table(name = "t_seckill_order", indexes = {
        @Index(name = "idx_user_id_goods_id", columnList = "user_id, goods_id")
})
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SeckillOrder implements Serializable {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "order_id")
    private Long orderId;

    @Column(name = "goods_id", nullable = false)
    private Long goodsId;

    @Column(name = "goods_name", nullable = false)
    private String goodsName;

    @Column(name = "goods_count")
    private Integer goodsCount;

    @Column(name = "goods_price", precision = 10, scale = 2)
    private BigDecimal goodsPrice;

    @Column(name = "seckill_price", precision = 10, scale = 2)
    private BigDecimal seckillPrice;

    @Column(name = "create_date", nullable = false)
    private LocalDateTime createDate;
}
