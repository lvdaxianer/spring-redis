package com.seckill.service;

import com.seckill.model.Order;
import com.seckill.model.SeckillGoods;
import com.seckill.model.SeckillOrder;
import com.seckill.repository.OrderRepository;
import com.seckill.repository.SeckillGoodsRepository;
import com.seckill.repository.SeckillOrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 秒杀服务集成测试
 * 使用真实的Redis和MySQL进行测试
 * @author lvdaxianer
 * @date 2024
 */
@SpringBootTest
@Transactional
class SeckillServiceIntegrationTest {

    @Autowired
    private SeckillService seckillService;

    @Autowired
    private SeckillGoodsRepository seckillGoodsRepository;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private SeckillOrderRepository seckillOrderRepository;

    @Autowired
    private RedisTemplate<String, Object> redisTemplate;

    private static final Long TEST_GOODS_ID = 9999L;
    private static final Long TEST_USER_ID_1 = 10001L;
    private static final Long TEST_USER_ID_2 = 10002L;

    @BeforeEach
    void setUp() {
        clearTestData();
        initTestGoods();
    }

    @org.springframework.transaction.annotation.Transactional
    void clearTestData() {
        List<SeckillOrder> seckillOrders = seckillOrderRepository.findByGoodsId(TEST_GOODS_ID);
        seckillOrderRepository.deleteAll(seckillOrders);
        
        List<Order> orders = orderRepository.findByGoodsId(TEST_GOODS_ID);
        orderRepository.deleteAll(orders);
        
        List<SeckillGoods> goodsList = seckillGoodsRepository.findAllByGoodsId(TEST_GOODS_ID);
        seckillGoodsRepository.deleteAll(goodsList);
        
        redisTemplate.delete("seckill:goods:" + TEST_GOODS_ID);
        redisTemplate.delete("seckill:stock:" + TEST_GOODS_ID);
        redisTemplate.delete("seckill:user:" + TEST_USER_ID_1 + ":" + TEST_GOODS_ID);
        redisTemplate.delete("seckill:user:" + TEST_USER_ID_2 + ":" + TEST_GOODS_ID);
        redisTemplate.delete("seckill:result:" + TEST_USER_ID_1 + ":" + TEST_GOODS_ID);
        redisTemplate.delete("seckill:result:" + TEST_USER_ID_2 + ":" + TEST_GOODS_ID);
    }

    void initTestGoods() {
        SeckillGoods goods = new SeckillGoods();
        goods.setGoodsId(TEST_GOODS_ID);
        goods.setGoodsName("测试商品-集成测试");
        goods.setSeckillPrice(new BigDecimal("99.00"));
        goods.setOriginalPrice(new BigDecimal("199.00"));
        goods.setStockCount(10);
        goods.setStartTime(LocalDateTime.now().minusHours(1));
        goods.setEndTime(LocalDateTime.now().plusHours(2));
        goods.setSeckillLimit(1);
        goods.setStatus(1);
        seckillGoodsRepository.save(goods);
        
        seckillService.initSeckillGoodsToRedis(TEST_GOODS_ID);
    }

    /**
     * 测试1: 正常秒杀成功
     */
    @Test
    void testSeckill_Success() {
        Long orderId = seckillService.seckill(TEST_USER_ID_1, TEST_GOODS_ID);
        
        assertTrue(orderId > 0, "秒杀成功应返回正数订单ID");
    }

    /**
     * 测试2: 一人一单 - 重复下单应失败
     */
    @Test
    void testOnePersonOneOrder_Duplicate() {
        seckillService.seckill(TEST_USER_ID_1, TEST_GOODS_ID);
        
        Long orderId = seckillService.seckill(TEST_USER_ID_1, TEST_GOODS_ID);
        
        assertEquals(-1L, orderId, "重复下单应返回-1");
    }

    /**
     * 测试3: 不同用户可以各自下单
     */
    @Test
    void testDifferentUsers_CanOrder() {
        Long orderId1 = seckillService.seckill(TEST_USER_ID_1, TEST_GOODS_ID);
        Long orderId2 = seckillService.seckill(TEST_USER_ID_2, TEST_GOODS_ID);
        
        assertTrue(orderId1 > 0, "用户1秒杀成功");
        assertTrue(orderId2 > 0, "用户2秒杀成功");
        assertNotEquals(orderId1, orderId2, "两个订单ID应不同");
    }

    /**
     * 测试4: 库存扣减
     */
    @Test
    void testStockDecrement() {
        seckillService.seckill(TEST_USER_ID_1, TEST_GOODS_ID);
        
        Object stock = redisTemplate.opsForValue().get("seckill:stock:" + TEST_GOODS_ID);
        assertEquals(9, Integer.parseInt(stock.toString()), "库存应扣减为9");
    }

    /**
     * 测试5: 获取秒杀结果
     */
    @Test
    void testGetSeckillResult() {
        Long orderId = seckillService.seckill(TEST_USER_ID_1, TEST_GOODS_ID);
        
        Long result = seckillService.getSeckillResult(TEST_USER_ID_1, TEST_GOODS_ID);
        
        assertEquals(orderId, result, "获取的订单ID应一致");
    }
}
