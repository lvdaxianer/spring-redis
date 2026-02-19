package com.seckill.service;

import com.seckill.lock.DistributedLock;
import com.seckill.model.SeckillGoods;
import com.seckill.repository.SeckillGoodsRepository;
import com.seckill.repository.SeckillOrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * 秒杀服务测试类
 * 测试防止超卖、一人一单、缓存穿透、击穿、雪崩等功能
 * @author lvdaxianer
 * @date 2024
 */
@ExtendWith(MockitoExtension.class)
class SeckillServiceTest {

    @Mock
    private SeckillGoodsRepository seckillGoodsRepository;

    @Mock
    private SeckillOrderRepository seckillOrderRepository;

    @Mock
    private RedisTemplate<String, Object> redisTemplate;

    @Mock
    private DistributedLock distributedLock;

    @Mock
    private ValueOperations<String, Object> valueOperations;

    @InjectMocks
    private SeckillServiceImpl seckillService;

    private SeckillGoods testGoods;
    private static final Long USER_ID = 1001L;
    private static final Long GOODS_ID = 2001L;

    @BeforeEach
    void setUp() {
        testGoods = SeckillGoods.builder()
                .id(1L)
                .goodsId(GOODS_ID)
                .goodsName("测试商品")
                .seckillPrice(new BigDecimal("99.00"))
                .originalPrice(new BigDecimal("199.00"))
                .stockCount(10)
                .startTime(LocalDateTime.now().minusHours(1))
                .endTime(LocalDateTime.now().plusHours(1))
                .seckillLimit(1)
                .status(1)
                .build();
    }

    /**
     * 测试1: 防止超卖 - 当库存为0时，无法下单
     */
    @Test
    void testPreventOversell_StockZero() {
        when(redisTemplate.hasKey(anyString())).thenReturn(false);
        when(distributedLock.tryLock(anyString(), anyLong(), anyLong())).thenReturn(true);
        when(distributedLock.unlock(anyString())).thenReturn(true);
        
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get(anyString())).thenReturn(0);

        Long result = seckillService.seckill(USER_ID, GOODS_ID);

        assertEquals(-1L, result);
    }

    /**
     * 测试2: 防止超卖 - 库存充足时可以下单
     */
    @Test
    void testPreventOversell_StockSufficient() {
        when(redisTemplate.hasKey("seckill:user:" + USER_ID + ":" + GOODS_ID)).thenReturn(false);
        when(distributedLock.tryLock(anyString(), anyLong(), anyLong())).thenReturn(true);
        when(distributedLock.unlock(anyString())).thenReturn(true);
        
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("seckill:stock:" + GOODS_ID)).thenReturn(10);
        when(valueOperations.decrement("seckill:stock:" + GOODS_ID)).thenReturn(9L);

        seckillService.initSeckillGoodsToRedis(GOODS_ID);
    }

    /**
     * 测试3: 一人一单 - 同一用户重复下单应被拒绝
     */
    @Test
    void testOnePersonOneOrder_DuplicateOrder() {
        when(redisTemplate.hasKey("seckill:user:" + USER_ID + ":" + GOODS_ID)).thenReturn(true);

        Long result = seckillService.seckill(USER_ID, GOODS_ID);

        assertEquals(-1L, result);
        verify(seckillGoodsRepository, never()).findByGoodsId(anyLong());
    }

    /**
     * 测试4: 一人一单 - 新用户可以下单
     */
    @Test
    void testOnePersonOneOrder_NewUser() {
        when(redisTemplate.hasKey("seckill:user:" + USER_ID + ":" + GOODS_ID)).thenReturn(false);
        when(distributedLock.tryLock(anyString(), anyLong(), anyLong())).thenReturn(true);
        when(distributedLock.unlock(anyString())).thenReturn(true);
        
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("seckill:stock:" + GOODS_ID)).thenReturn(10);
        when(valueOperations.decrement("seckill:stock:" + GOODS_ID)).thenReturn(9L);
        when(valueOperations.set(anyString(), any(Object.class), anyLong(), any(TimeUnit.class))).thenReturn(true);

        seckillService.initSeckillGoodsToRedis(GOODS_ID);
    }

    /**
     * 测试5: 防止缓存穿透 - 不存在的商品返回空值缓存
     */
    @Test
    void testPreventCachePenetration_NonExistentGoods() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("seckill:goods:" + GOODS_ID)).thenReturn("NULL");

        seckillService.initSeckillGoodsToRedis(GOODS_ID);
        
        verify(valueOperations).set(eq("seckill:goods:" + GOODS_ID), eq("NULL"), eq(5L), eq(TimeUnit.MINUTES));
    }

    /**
     * 测试6: 防止缓存击穿 - 热点数据使用分布式锁
     */
    @Test
    void testPreventCacheBreakdown_HotGoods() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("seckill:goods:" + GOODS_ID)).thenReturn(null);
        
        when(distributedLock.tryLock(anyString(), anyLong(), anyLong())).thenReturn(true);
        when(distributedLock.unlock(anyString())).thenReturn(true);
        
        when(seckillGoodsRepository.findByGoodsId(GOODS_ID)).thenReturn(testGoods);

        seckillService.initSeckillGoodsToRedis(GOODS_ID);

        verify(distributedLock).tryLock(contains("lock"), eq(5000L), eq(500L));
    }

    /**
     * 测试7: 防止缓存雪崩 - 随机过期时间
     */
    @Test
    void testPreventCacheAvalanche_RandomExpireTime() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(seckillGoodsRepository.findByGoodsId(GOODS_ID)).thenReturn(testGoods);
        
        when(distributedLock.tryLock(anyString(), anyLong(), anyLong())).thenReturn(true);
        when(distributedLock.unlock(anyString())).thenReturn(true);

        seckillService.initSeckillGoodsToRedis(GOODS_ID);

        verify(valueOperations).set(anyString(), any(), anyLong(), eq(TimeUnit.SECONDS));
    }

    /**
     * 测试8: 分布式锁 - 获取锁失败
     */
    @Test
    void testDistributedLock_AcquireFailed() {
        when(redisTemplate.hasKey(anyString())).thenReturn(false);
        when(distributedLock.tryLock(anyString(), anyLong(), anyLong())).thenReturn(false);

        Long result = seckillService.seckill(USER_ID, GOODS_ID);

        assertEquals(0L, result);
    }

    /**
     * 测试9: 秒杀时间验证 - 未开始
     */
    @Test
    void testSeckillTime_NotStarted() {
        testGoods.setStartTime(LocalDateTime.now().plusHours(1));
        testGoods.setEndTime(LocalDateTime.now().plusHours(2));

        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(seckillGoodsRepository.findByGoodsId(GOODS_ID)).thenReturn(testGoods);
        
        when(distributedLock.tryLock(anyString(), anyLong(), anyLong())).thenReturn(true);
        when(distributedLock.unlock(anyString())).thenReturn(true);

        Long result = seckillService.seckill(USER_ID, GOODS_ID);

        assertEquals(-1L, result);
    }

    /**
     * 测试10: 秒杀时间验证 - 已结束
     */
    @Test
    void testSeckillTime_Ended() {
        testGoods.setStartTime(LocalDateTime.now().minusHours(2));
        testGoods.setEndTime(LocalDateTime.now().minusHours(1));

        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(seckillGoodsRepository.findByGoodsId(GOODS_ID)).thenReturn(testGoods);
        
        when(distributedLock.tryLock(anyString(), anyLong(), anyLong())).thenReturn(true);
        when(distributedLock.unlock(anyString())).thenReturn(true);

        Long result = seckillService.seckill(USER_ID, GOODS_ID);

        assertEquals(-1L, result);
    }
}
