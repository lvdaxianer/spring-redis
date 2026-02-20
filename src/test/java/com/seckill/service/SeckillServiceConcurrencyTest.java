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

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 秒杀服务并发测试
 * 验证高并发场景下的正确性
 * @author lvdaxianer
 * @date 2024
 */
@SpringBootTest
class SeckillServiceConcurrencyTest {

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

    private static final Long TEST_GOODS_ID = 8888L;

    @BeforeEach
    void setUp() {
        clearTestData();
        initTestGoods(10);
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
        
        for (int i = 0; i < 20; i++) {
            redisTemplate.delete("seckill:user:" + (20000L + i) + ":" + TEST_GOODS_ID);
            redisTemplate.delete("seckill:result:" + (20000L + i) + ":" + TEST_GOODS_ID);
            redisTemplate.delete("seckill:user:" + (30000L + i) + ":" + TEST_GOODS_ID);
            redisTemplate.delete("seckill:result:" + (30000L + i) + ":" + TEST_GOODS_ID);
            redisTemplate.delete("seckill:user:" + (40000L + i) + ":" + TEST_GOODS_ID);
            redisTemplate.delete("seckill:result:" + (40000L + i) + ":" + TEST_GOODS_ID);
            redisTemplate.delete("seckill:user:" + (50000L + i) + ":" + TEST_GOODS_ID);
            redisTemplate.delete("seckill:result:" + (50000L + i) + ":" + TEST_GOODS_ID);
        }
    }

    void initTestGoods(int stockCount) {
        SeckillGoods goods = new SeckillGoods();
        goods.setGoodsId(TEST_GOODS_ID);
        goods.setGoodsName("并发测试商品");
        goods.setSeckillPrice(new BigDecimal("99.00"));
        goods.setOriginalPrice(new BigDecimal("199.00"));
        goods.setStockCount(stockCount);
        goods.setStartTime(LocalDateTime.now().minusHours(1));
        goods.setEndTime(LocalDateTime.now().plusHours(2));
        goods.setSeckillLimit(1);
        goods.setStatus(1);
        seckillGoodsRepository.save(goods);
        
        seckillService.initSeckillGoodsToRedis(TEST_GOODS_ID);
    }

    /**
     * 测试1: 10件商品，11个线程并发抢
     * 预期结果: 10个成功，1个失败
     */
    @Test
    void testSeckill_10Products_11Threads() throws InterruptedException {
        int threadCount = 11;
        int stockCount = 10;
        
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        
        List<Future<Long>> futures = new ArrayList<>();
        
        for (int i = 0; i < threadCount; i++) {
            final Long userId = 20000L + i;
            Future<Long> future = executor.submit(() -> {
                try {
                    startLatch.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return seckillService.seckill(userId, TEST_GOODS_ID);
            });
            futures.add(future);
        }
        
        startLatch.countDown();
        executor.shutdown();
        executor.awaitTermination(30, TimeUnit.SECONDS);
        
        int successCount = 0;
        int failCount = 0;
        int waitingCount = 0;
        
        for (int i = 0; i < futures.size(); i++) {
            try {
                Long result = futures.get(i).get();
                System.out.println("用户" + (20000L + i) + " 返回: " + result);
                if (result > 0) {
                    successCount++;
                } else if (result == 0) {
                    waitingCount++;
                } else {
                    failCount++;
                }
            } catch (Exception e) {
                failCount++;
                System.out.println("用户" + (20000L + i) + " 异常: " + e.getMessage());
            }
        }
        
        System.out.println("=== 测试结果 ===");
        System.out.println("总库存: " + stockCount);
        System.out.println("总线程数: " + threadCount);
        System.out.println("成功数: " + successCount);
        System.out.println("失败数: " + failCount);
        System.out.println("排队中: " + waitingCount);
        
        assertTrue(successCount <= stockCount, "成功数不应超过库存");
    }

    /**
     * 测试2: 100件商品，6个线程并发抢
     * 预期结果: 6个全部成功，库存剩余94
     */
    @Test
    void testSeckill_100Products_6Threads() throws InterruptedException {
        clearTestData();
        initTestGoods(100);
        
        int threadCount = 6;
        int stockCount = 100;
        
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        
        List<Future<Long>> futures = new ArrayList<>();
        
        for (int i = 0; i < threadCount; i++) {
            final Long userId = 30000L + i;
            Future<Long> future = executor.submit(() -> {
                startLatch.await();
                return seckillService.seckill(userId, TEST_GOODS_ID);
            });
            futures.add(future);
        }
        
        startLatch.countDown();
        executor.shutdown();
        executor.awaitTermination(10, TimeUnit.SECONDS);
        
        int successCount = 0;
        
        for (Future<Long> future : futures) {
            try {
                Long result = future.get();
                if (result > 0) {
                    successCount++;
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        
        System.out.println("=== 测试结果 ===");
        System.out.println("总库存: " + stockCount);
        System.out.println("总线程数: " + threadCount);
        System.out.println("成功数: " + successCount);
        
        assertEquals(threadCount, successCount, "6个线程应全部成功");
        
        Object stock = redisTemplate.opsForValue().get("seckill:stock:" + TEST_GOODS_ID);
        assertEquals(stockCount - threadCount, Integer.parseInt(stock.toString()), "库存应为94");
    }

    /**
     * 测试3: 1件商品，多个线程同时抢
     * 预期结果: 只有1个成功
     */
    @Test
    void testSeckill_1Product_ManyThreads() throws InterruptedException {
        clearTestData();
        initTestGoods(1);
        
        int threadCount = 20;
        
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        
        List<Future<Long>> futures = new ArrayList<>();
        
        for (int i = 0; i < threadCount; i++) {
            final Long userId = 40000L + i;
            Future<Long> future = executor.submit(() -> {
                startLatch.await();
                return seckillService.seckill(userId, TEST_GOODS_ID);
            });
            futures.add(future);
        }
        
        startLatch.countDown();
        executor.shutdown();
        executor.awaitTermination(10, TimeUnit.SECONDS);
        
        int successCount = 0;
        
        for (Future<Long> future : futures) {
            try {
                Long result = future.get();
                if (result > 0) {
                    successCount++;
                    System.out.println("秒杀成功, orderId=" + result);
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        
        System.out.println("=== 测试结果 ===");
        System.out.println("总库存: 1");
        System.out.println("总线程数: " + threadCount);
        System.out.println("成功数: " + successCount);
        
        assertEquals(1, successCount, "1件商品只有1个线程能成功");
        
        Object stock = redisTemplate.opsForValue().get("seckill:stock:" + TEST_GOODS_ID);
        assertEquals(0, Integer.parseInt(stock.toString()), "库存应为0");
    }

    /**
     * 测试4: 验证库存不会变成负数
     * 10件商品，20个线程同时抢
     */
    @Test
    void testStockNeverNegative() throws InterruptedException {
        clearTestData();
        initTestGoods(10);
        
        int threadCount = 20;
        
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        
        List<Future<Long>> futures = new ArrayList<>();
        
        for (int i = 0; i < threadCount; i++) {
            final Long userId = 50000L + i;
            Future<Long> future = executor.submit(() -> {
                startLatch.await();
                return seckillService.seckill(userId, TEST_GOODS_ID);
            });
            futures.add(future);
        }
        
        startLatch.countDown();
        executor.shutdown();
        executor.awaitTermination(10, TimeUnit.SECONDS);
        
        Object stockObj = redisTemplate.opsForValue().get("seckill:stock:" + TEST_GOODS_ID);
        int stock = Integer.parseInt(stockObj.toString());
        
        System.out.println("=== 测试结果 ===");
        System.out.println("最终库存: " + stock);
        
        assertTrue(stock >= 0, "库存不应该为负数");
        assertEquals(0, stock, "10件商品被抢完，库存应为0");
    }
}
