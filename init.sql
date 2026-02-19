-- 初始化数据库脚本
CREATE DATABASE IF NOT EXISTS seckill_db DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

USE seckill_db;

-- 秒杀商品表
CREATE TABLE IF NOT EXISTS `t_seckill_goods` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `goods_id` BIGINT NOT NULL COMMENT '商品ID',
    `goods_name` VARCHAR(255) NOT NULL COMMENT '商品名称',
    `goods_title` VARCHAR(255) DEFAULT NULL COMMENT '商品标题',
    `goods_img` VARCHAR(255) DEFAULT NULL COMMENT '商品图片',
    `goods_detail` TEXT COMMENT '商品详情',
    `seckill_price` DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '秒杀价格',
    `original_price` DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '原价',
    `stock_count` INT NOT NULL DEFAULT 0 COMMENT '库存数量',
    `start_time` DATETIME NOT NULL COMMENT '秒杀开始时间',
    `end_time` DATETIME NOT NULL COMMENT '秒杀结束时间',
    `seckill_limit` INT NOT NULL DEFAULT 1 COMMENT '限购数量',
    `seckill_rate` INT DEFAULT 100 COMMENT '秒杀概率',
    `status` INT NOT NULL DEFAULT 1 COMMENT '状态 0:禁用 1:启用',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_goods_id` (`goods_id`),
    KEY `idx_start_time` (`start_time`),
    KEY `idx_end_time` (`end_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='秒杀商品表';

-- 订单表
CREATE TABLE IF NOT EXISTS `t_order` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `user_id` BIGINT NOT NULL COMMENT '用户ID',
    `goods_id` BIGINT NOT NULL COMMENT '商品ID',
    `delivery_addr_id` BIGINT DEFAULT NULL COMMENT '收货地址ID',
    `goods_name` VARCHAR(255) NOT NULL COMMENT '商品名称',
    `goods_count` INT NOT NULL DEFAULT 0 COMMENT '商品数量',
    `goods_price` DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '商品价格',
    `order_channel` INT NOT NULL DEFAULT 1 COMMENT '订单渠道 1:PC 2:Android 3:iOS',
    `status` INT NOT NULL DEFAULT 0 COMMENT '订单状态 0:新建 1:已支付 2:已发货 3:已收货 4:已完成',
    `create_date` DATETIME DEFAULT NULL COMMENT '订单创建时间',
    `pay_date` DATETIME DEFAULT NULL COMMENT '支付时间',
    PRIMARY KEY (`id`),
    KEY `idx_user_id` (`user_id`),
    KEY `idx_goods_id` (`goods_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='订单表';

-- 秒杀订单表 (实现一人一单)
CREATE TABLE IF NOT EXISTS `t_seckill_order` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `user_id` BIGINT NOT NULL COMMENT '用户ID',
    `order_id` BIGINT NOT NULL COMMENT '订单ID',
    `goods_id` BIGINT NOT NULL COMMENT '商品ID',
    `goods_name` VARCHAR(255) NOT NULL COMMENT '商品名称',
    `goods_count` INT NOT NULL DEFAULT 0 COMMENT '商品数量',
    `goods_price` DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '商品价格',
    `seckill_price` DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '秒杀价格',
    `create_date` DATETIME NOT NULL COMMENT '创建时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_goods` (`user_id`, `goods_id`),
    KEY `idx_user_id` (`user_id`),
    KEY `idx_goods_id` (`goods_id`),
    KEY `idx_order_id` (`order_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='秒杀订单表';

-- 插入测试数据
INSERT INTO `t_seckill_goods` (`goods_id`, `goods_name`, `goods_title`, `goods_img`, `seckill_price`, `original_price`, `stock_count`, `start_time`, `end_time`, `seckill_limit`, `status`)
VALUES 
(2001, 'iPhone 15 Pro', 'Apple iPhone 15 Pro 256GB', '/img/iphone15.jpg', 7999.00, 8999.00, 100, NOW(), DATE_ADD(NOW(), INTERVAL 1 DAY), 1, 1),
(2002, 'MacBook Pro 14', 'MacBook Pro 14英寸 M3芯片', '/img/macbook.jpg', 12999.00, 15999.00, 50, NOW(), DATE_ADD(NOW(), INTERVAL 1 DAY), 1, 1),
(2003, 'AirPods Pro 2', 'AirPods Pro 第二代', '/img/airpods.jpg', 1699.00, 1999.00, 200, NOW(), DATE_ADD(NOW(), INTERVAL 1 DAY), 1, 1);
