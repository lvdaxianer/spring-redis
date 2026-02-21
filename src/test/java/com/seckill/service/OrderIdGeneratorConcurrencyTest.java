package com.seckill.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.RedisTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 订单ID生成器并发测试
 * 验证高并发场景下订单ID的唯一性
 * @author lvdaxianer
 * @date 2024
 */
@DisplayName("订单ID生成器测试")
class OrderIdGeneratorConcurrencyTest {

    /**
     * 雪花算法单元测试 - 不需要Redis
     */
    @Nested
    @DisplayName("雪花算法单元测试")
    class SnowflakeUnitTest {

        private OrderIdGeneratorService orderIdGeneratorService;

        @BeforeEach
        void setUp() {
            orderIdGeneratorService = new OrderIdGeneratorService();
        }

        @Test
        @DisplayName("测试雪花算法在1000并发下是否产生重复ID")
        void testSnowflakeId_Concurrent1000_NoDuplicate() throws InterruptedException {
            int threadCount = 1000;
            ExecutorService executor = Executors.newFixedThreadPool(100);
            CountDownLatch startLatch = new CountDownLatch(1);
            CountDownLatch endLatch = new CountDownLatch(threadCount);

            ConcurrentHashMap<Long, Integer> orderIds = new ConcurrentHashMap<>();
            AtomicInteger successCount = new AtomicInteger(0);

            for (int i = 0; i < threadCount; i++) {
                final int dataCenterId = i % 32;
                final int machineId = i % 32;
                executor.submit(() -> {
                    try {
                        startLatch.await();
                        long orderId = orderIdGeneratorService.generateIdBySnowflake(dataCenterId, machineId);
                        orderIds.put(orderId, 1);
                        successCount.incrementAndGet();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        endLatch.countDown();
                    }
                });
            }

            startLatch.countDown();
            boolean completed = endLatch.await(60, TimeUnit.SECONDS);
            executor.shutdown();
            executor.awaitTermination(10, TimeUnit.SECONDS);

            assertTrue(completed, "测试应在60秒内完成");

            Set<Long> uniqueOrderIds = new HashSet<>(orderIds.keySet());

            System.out.println("=== 雪花算法 1000并发测试结果 ===");
            System.out.println("总生成数: " + successCount.get());
            System.out.println("唯一ID数: " + uniqueOrderIds.size());
            System.out.println("重复数: " + (successCount.get() - uniqueOrderIds.size()));

            assertEquals(threadCount, successCount.get(), "应成功生成1000个ID");
            assertEquals(threadCount, uniqueOrderIds.size(), "1000个并发下不应产生重复ID");
        }

        @Test
        @DisplayName("测试雪花算法生成ID为正数")
        void testSnowflakeId_IsPositive() {
            for (int i = 0; i < 100; i++) {
                long id = orderIdGeneratorService.generateIdBySnowflake(1, 1);
                assertTrue(id > 0, "雪花算法生成的ID应为正数");
            }
        }

        @Test
        @DisplayName("测试雪花算法连续生成ID递增")
        void testSnowflakeId_SequenceIncrement() {
            List<Long> ids = new ArrayList<>();
            for (int i = 0; i < 1000; i++) {
                ids.add(orderIdGeneratorService.generateIdBySnowflake(1, 1));
            }

            for (int i = 0; i < ids.size() - 1; i++) {
                assertTrue(ids.get(i + 1) > ids.get(i), "连续生成的ID应递增");
            }
        }

        @Test
        @DisplayName("测试雪花算法不同机器ID生成不同ID")
        void testSnowflakeId_DifferentMachineIds() {
            Set<Long> ids = new HashSet<>();
            for (int dc = 0; dc < 32; dc++) {
                for (int mc = 0; mc < 32; mc++) {
                    ids.add(orderIdGeneratorService.generateIdBySnowflake(dc, mc));
                }
            }
            assertEquals(32 * 32, ids.size(), "不同机器ID应生成不同ID");
        }
    }

    /**
     * UUID生成单元测试 - 不需要Redis
     */
    @Nested
    @DisplayName("UUID单元测试")
    class UuidUnitTest {

        private OrderIdGeneratorService orderIdGeneratorService;

        @BeforeEach
        void setUp() {
            orderIdGeneratorService = new OrderIdGeneratorService();
        }

        @Test
        @DisplayName("测试UUID生成是否唯一")
        void testGenerateUuid_NoDuplicate() throws InterruptedException {
            int threadCount = 1000;
            ExecutorService executor = Executors.newFixedThreadPool(100);
            CountDownLatch startLatch = new CountDownLatch(1);
            CountDownLatch endLatch = new CountDownLatch(threadCount);

            ConcurrentHashMap<String, Integer> uuids = new ConcurrentHashMap<>();
            AtomicInteger successCount = new AtomicInteger(0);

            for (int i = 0; i < threadCount; i++) {
                executor.submit(() -> {
                    try {
                        startLatch.await();
                        String uuid = orderIdGeneratorService.generateUuid();
                        uuids.put(uuid, uuid.hashCode());
                        successCount.incrementAndGet();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        endLatch.countDown();
                    }
                });
            }

            startLatch.countDown();
            boolean completed = endLatch.await(30, TimeUnit.SECONDS);
            executor.shutdown();
            executor.awaitTermination(10, TimeUnit.SECONDS);

            assertTrue(completed, "测试应在30秒内完成");

            Set<String> uniqueUuids = new HashSet<>(uuids.keySet());

            System.out.println("=== UUID 1000并发测试结果 ===");
            System.out.println("总生成数: " + successCount.get());
            System.out.println("唯一UUID数: " + uniqueUuids.size());

            assertEquals(threadCount, successCount.get(), "应成功生成1000个UUID");
            assertEquals(threadCount, uniqueUuids.size(), "UUID应保证全局唯一");
        }

        @Test
        @DisplayName("测试UUID格式")
        void testGenerateUuid_Format() {
            String uuid = orderIdGeneratorService.generateUuid();
            assertEquals(32, uuid.length(), "UUID长度应为32位");
            assertTrue(uuid.matches("^[a-f0-9]+$"), "UUID应只包含小写十六进制字符");
        }
    }

    /**
     * Redis集成测试 - 需要Redis
     */
    @Nested
    @SpringBootTest
    @DisplayName("Redis集成测试")
    class RedisIntegrationTest {

        @Autowired
        private OrderIdGeneratorService orderIdGeneratorService;

        @Autowired
        private RedisTemplate<String, Object> redisTemplate;

        private static final String ORDER_ID_KEY = "order:id:";

        @BeforeEach
        void setUp() {
            clearOrderIdKeys();
        }

        private void clearOrderIdKeys() {
            java.time.LocalDate today = java.time.LocalDate.now();
            String dateKey = ORDER_ID_KEY + today.format(java.time.format.DateTimeFormatter.BASIC_ISO_DATE);
            redisTemplate.delete(dateKey);
        }

        @Test
        @DisplayName("测试1000并发下generateOrderId是否产生重复ID")
        void testGenerateOrderId_Concurrent1000_NoDuplicate() throws InterruptedException {
            int threadCount = 1000;
            ExecutorService executor = Executors.newFixedThreadPool(100);
            CountDownLatch startLatch = new CountDownLatch(1);
            CountDownLatch endLatch = new CountDownLatch(threadCount);

            ConcurrentHashMap<String, Integer> orderIds = new ConcurrentHashMap<>();
            AtomicInteger successCount = new AtomicInteger(0);

            for (int i = 0; i < threadCount; i++) {
                executor.submit(() -> {
                    try {
                        startLatch.await();
                        String orderId = orderIdGeneratorService.generateOrderId();
                        orderIds.put(orderId, orderId.hashCode());
                        successCount.incrementAndGet();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        endLatch.countDown();
                    }
                });
            }

            startLatch.countDown();
            boolean completed = endLatch.await(60, TimeUnit.SECONDS);
            executor.shutdown();
            executor.awaitTermination(10, TimeUnit.SECONDS);

            assertTrue(completed, "测试应在60秒内完成");

            Set<String> uniqueOrderIds = new HashSet<>(orderIds.keySet());

            System.out.println("=== generateOrderId 1000并发测试结果 ===");
            System.out.println("总生成数: " + successCount.get());
            System.out.println("唯一ID数: " + uniqueOrderIds.size());
            System.out.println("重复数: " + (successCount.get() - uniqueOrderIds.size()));

            assertEquals(threadCount, successCount.get(), "应成功生成1000个订单ID");
            assertEquals(threadCount, uniqueOrderIds.size(), "1000个并发下不应产生重复ID");
        }

        @Test
        @DisplayName("测试1000并发下generateOrderIdWithLua是否产生重复ID")
        void testGenerateOrderIdWithLua_Concurrent1000_NoDuplicate() throws InterruptedException {
            String prefix = "SK";
            int threadCount = 1000;
            ExecutorService executor = Executors.newFixedThreadPool(100);
            CountDownLatch startLatch = new CountDownLatch(1);
            CountDownLatch endLatch = new CountDownLatch(threadCount);

            ConcurrentHashMap<String, Integer> orderIds = new ConcurrentHashMap<>();
            AtomicInteger successCount = new AtomicInteger(0);

            for (int i = 0; i < threadCount; i++) {
                executor.submit(() -> {
                    try {
                        startLatch.await();
                        String orderId = orderIdGeneratorService.generateOrderIdWithLua(prefix);
                        orderIds.put(orderId, orderId.hashCode());
                        successCount.incrementAndGet();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        endLatch.countDown();
                    }
                });
            }

            startLatch.countDown();
            boolean completed = endLatch.await(60, TimeUnit.SECONDS);
            executor.shutdown();
            executor.awaitTermination(10, TimeUnit.SECONDS);

            assertTrue(completed, "测试应在60秒内完成");

            Set<String> uniqueOrderIds = new HashSet<>(orderIds.keySet());

            System.out.println("=== generateOrderIdWithLua 1000并发测试结果 ===");
            System.out.println("总生成数: " + successCount.get());
            System.out.println("唯一ID数: " + uniqueOrderIds.size());
            System.out.println("重复数: " + (successCount.get() - uniqueOrderIds.size()));

            assertEquals(threadCount, successCount.get(), "应成功生成1000个订单ID");
            assertEquals(threadCount, uniqueOrderIds.size(), "1000个并发下不应产生重复ID");
        }

        @Test
        @DisplayName("测试批量生成订单ID是否唯一")
        void testGenerateBatchOrderIds_NoDuplicate() {
            String prefix = "DD";
            int batchSize = 100;

            List<String> orderIds = orderIdGeneratorService.generateBatchOrderIds(prefix, batchSize);

            Set<String> uniqueOrderIds = new HashSet<>(orderIds);

            System.out.println("=== 批量生成订单ID测试结果 ===");
            System.out.println("总生成数: " + orderIds.size());
            System.out.println("唯一ID数: " + uniqueOrderIds.size());

            assertEquals(batchSize, orderIds.size(), "应生成指定数量的订单ID");
            assertEquals(batchSize, uniqueOrderIds.size(), "批量生成不应产生重复ID");
        }

        @Test
        @DisplayName("测试generateOrderId格式是否正确")
        void testGenerateOrderId_Format() {
            String orderId = orderIdGeneratorService.generateOrderId();

            assertNotNull(orderId, "订单ID不应为空");
            assertTrue(orderId.length() >= 18, "订单ID长度应至少为18位");
            assertTrue(orderId.matches("^\\d+$"), "订单ID应只包含数字");

            System.out.println("生成的订单ID: " + orderId);
            System.out.println("订单ID长度: " + orderId.length());
        }

        @Test
        @DisplayName("测试generateOrderIdWithPrefix格式是否正确")
        void testGenerateOrderIdWithPrefix_Format() {
            String prefix = "SK";
            String orderId = orderIdGeneratorService.generateOrderIdWithPrefix(prefix);

            assertNotNull(orderId, "订单ID不应为空");
            assertTrue(orderId.startsWith(prefix), "订单ID应以指定前缀开头");
            assertTrue(orderId.substring(prefix.length()).matches("^\\d+$"), "订单号部分应只包含数字");

            System.out.println("生成的订单ID: " + orderId);
        }

        @Test
        @DisplayName("测试连续生成订单ID序列号递增")
        void testGenerateOrderId_SequenceIncrement() {
            List<String> orderIds = new ArrayList<>();
            for (int i = 0; i < 10; i++) {
                orderIds.add(orderIdGeneratorService.generateOrderId());
            }

            for (int i = 0; i < orderIds.size() - 1; i++) {
                String current = orderIds.get(i);
                String next = orderIds.get(i + 1);
                long currentSeq = Long.parseLong(current.substring(13, 22));
                long nextSeq = Long.parseLong(next.substring(13, 22));
                assertTrue(nextSeq >= currentSeq, "序列号应递增或保持不变");
            }

            System.out.println("连续生成的订单ID序列号递增验证通过");
        }

        @Test
        @DisplayName("测试100并发下多种生成方法综合唯一性")
        void testMixedGenerationMethods_Concurrent100_NoDuplicate() throws InterruptedException {
            int threadCount = 100;
            ExecutorService executor = Executors.newFixedThreadPool(50);
            CountDownLatch startLatch = new CountDownLatch(1);
            CountDownLatch endLatch = new CountDownLatch(threadCount * 3);

            ConcurrentHashMap<String, Integer> allOrderIds = new ConcurrentHashMap<>();
            AtomicInteger successCount = new AtomicInteger(0);

            for (int i = 0; i < threadCount; i++) {
                final int index = i;
                executor.submit(() -> {
                    try {
                        startLatch.await();
                        String orderId = orderIdGeneratorService.generateOrderId();
                        allOrderIds.put(orderId, 1);
                        successCount.incrementAndGet();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        endLatch.countDown();
                    }
                });

                executor.submit(() -> {
                    try {
                        startLatch.await();
                        String orderId = orderIdGeneratorService.generateOrderIdWithLua("SK");
                        allOrderIds.put(orderId, 1);
                        successCount.incrementAndGet();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        endLatch.countDown();
                    }
                });

                executor.submit(() -> {
                    try {
                        startLatch.await();
                        long orderId = orderIdGeneratorService.generateIdBySnowflake(index % 32, index % 32);
                        allOrderIds.put(String.valueOf(orderId), 1);
                        successCount.incrementAndGet();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        endLatch.countDown();
                    }
                });
            }

            startLatch.countDown();
            boolean completed = endLatch.await(60, TimeUnit.SECONDS);
            executor.shutdown();
            executor.awaitTermination(10, TimeUnit.SECONDS);

            assertTrue(completed, "测试应在60秒内完成");

            Set<String> uniqueOrderIds = new HashSet<>(allOrderIds.keySet());

            System.out.println("=== 混合生成方法 100并发测试结果 ===");
            System.out.println("总生成数: " + successCount.get());
            System.out.println("唯一ID数: " + uniqueOrderIds.size());
            System.out.println("重复数: " + (successCount.get() - uniqueOrderIds.size()));

            assertEquals(threadCount * 3, successCount.get(), "应成功生成300个ID");
            assertEquals(threadCount * 3, uniqueOrderIds.size(), "300个ID应全部唯一");
        }
    }
}
