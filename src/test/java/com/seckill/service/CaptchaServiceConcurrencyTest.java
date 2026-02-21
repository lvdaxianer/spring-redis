package com.seckill.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.RedisTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证码服务并发测试
 * 验证IP分段锁在并发场景下的正确性
 * @author lvdaxianer
 * @date 2024
 */
@DisplayName("验证码服务测试")
class CaptchaServiceConcurrencyTest {

    @Nested
    @SpringBootTest
    @DisplayName("验证码并发测试")
    class CaptchaConcurrencyTest {

        @Autowired
        private CaptchaService captchaService;

        @Autowired
        private RedisTemplate<String, Object> redisTemplate;

        private static final String CAPTCHA_COUNT_KEY = "captcha:count:";
        private static final String CAPTCHA_KEY = "captcha:";

        @BeforeEach
        void setUp() {
            clearCaptchaKeys();
        }

        private void clearCaptchaKeys() {
            // 清理测试IP的计数key
            for (int i = 1; i <= 100; i++) {
                String ip = "192.168.1." + i;
                redisTemplate.delete(CAPTCHA_COUNT_KEY + ip);
            }
            // 清理测试手机号的验证码key
            for (int i = 1; i <= 100; i++) {
                String phone = "1380000000" + String.format("%02d", i);
                redisTemplate.delete(CAPTCHA_KEY + "sms:" + phone);
            }
        }

        @Test
        @DisplayName("测试同一IP并发请求，验证分段锁生效（最多5次）")
        void testSameIpConcurrent_MaxFiveSuccess() throws InterruptedException {
            String ip = "192.168.1.1";
            String phone = "13800000001";
            int threadCount = 10;

            ExecutorService executor = Executors.newFixedThreadPool(threadCount);
            CountDownLatch startLatch = new CountDownLatch(1);
            CountDownLatch endLatch = new CountDownLatch(threadCount);

            AtomicInteger successCount = new AtomicInteger(0);
            List<String> captchas = new CopyOnWriteArrayList<>();

            for (int i = 0; i < threadCount; i++) {
                executor.submit(() -> {
                    try {
                        startLatch.await();
                        String captcha = captchaService.generateSmsCaptcha(phone, ip);
                        if (captcha != null) {
                            successCount.incrementAndGet();
                            captchas.add(captcha);
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        endLatch.countDown();
                    }
                });
            }

            startLatch.countDown();
            executor.shutdown();
            executor.awaitTermination(30, TimeUnit.SECONDS);

            System.out.println("=== 同一IP并发测试结果 ===");
            System.out.println("总请求数: " + threadCount);
            System.out.println("成功数: " + successCount.get());
            System.out.println("验证码: " + captchas);

            // 分段锁保证串行执行，每个IP最多5次
            assertTrue(successCount.get() <= 5, "同一IP并发应最多5次成功");
            
            // 如果只有1个线程成功，说明完全没有并发保护
            // 5次成功说明：锁生效 + 正确限制
            assertTrue(successCount.get() > 1, "分段锁应允许多次成功（串行执行）");
        }

        @Test
        @DisplayName("测试不同IP并发请求，各IP独立限制")
        void testDifferentIpConcurrent_EachIpLimited() throws InterruptedException {
            int threadCountPerIp = 5;
            int ipCount = 10;

            ExecutorService executor = Executors.newFixedThreadPool(50);
            CountDownLatch startLatch = new CountDownLatch(1);
            CountDownLatch endLatch = new CountDownLatch(ipCount * threadCountPerIp);

            AtomicInteger totalSuccessCount = new AtomicInteger(0);

            for (int i = 0; i < ipCount; i++) {
                final String ip = "192.168.1." + (i + 1);
                final String phone = "138000000" + String.format("%02d", i + 1);

                for (int j = 0; j < threadCountPerIp; j++) {
                    executor.submit(() -> {
                        try {
                            startLatch.await();
                            String captcha = captchaService.generateSmsCaptcha(phone, ip);
                            if (captcha != null) {
                                totalSuccessCount.incrementAndGet();
                            }
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        } finally {
                            endLatch.countDown();
                        }
                    });
                }
            }

            startLatch.countDown();
            executor.shutdown();
            executor.awaitTermination(30, TimeUnit.SECONDS);

            int expectedMaxSuccess = ipCount * 5; // 每个IP最多5次

            System.out.println("=== 不同IP并发测试结果 ===");
            System.out.println("总IP数: " + ipCount);
            System.out.println("每IP请求数: " + threadCountPerIp);
            System.out.println("总成功数: " + totalSuccessCount.get());
            System.out.println("预期最大成功数: " + expectedMaxSuccess);

            assertTrue(totalSuccessCount.get() <= expectedMaxSuccess, 
                "成功数不应超过每个IP独立限制的总和");
        }

        @Test
        @DisplayName("测试验证码格式正确")
        void testCaptchaFormat() {
            String ip = "192.168.1.50";
            String phone = "13800000050";

            String captcha = captchaService.generateSmsCaptcha(phone, ip);

            assertNotNull(captcha, "验证码不应为空");
            assertEquals(6, captcha.length(), "验证码长度应为6位");
            assertTrue(captcha.matches("^\\d{6}$"), "验证码应为6位数字");

            System.out.println("生成的验证码: " + captcha);
        }

        @Test
        @DisplayName("测试验证码验证成功")
        void testVerifyCaptchaSuccess() {
            String ip = "192.168.1.60";
            String phone = "13800000060";

            String captcha = captchaService.generateSmsCaptcha(phone, ip);
            assertNotNull(captcha, "应能生成验证码");

            boolean result = captchaService.verifySmsCaptcha(phone, captcha);
            assertTrue(result, "正确的验证码应验证成功");

            System.out.println("验证码验证成功");
        }

        @Test
        @DisplayName("测试验证码验证失败")
        void testVerifyCaptchaFail() {
            String ip = "192.168.1.70";
            String phone = "13800000070";

            captchaService.generateSmsCaptcha(phone, ip);

            boolean result = captchaService.verifySmsCaptcha(phone, "000000");
            assertFalse(result, "错误的验证码应验证失败");

            System.out.println("验证码验证失败（预期行为）");
        }

        @Test
        @DisplayName("测试验证码超过5次后返回null")
        void testCaptchaCountExceeded() {
            String ip = "192.168.1.80";
            String phone = "13800000080";

            // 前5次应该成功
            for (int i = 0; i < 5; i++) {
                String captcha = captchaService.generateSmsCaptcha(phone, ip);
                assertNotNull(captcha, "第" + (i + 1) + "次应成功");
            }

            // 第6次应该失败
            String captcha = captchaService.generateSmsCaptcha(phone, ip);
            assertNull(captcha, "第6次应返回null");

            System.out.println("验证码次数限制验证通过");
        }
    }
}
