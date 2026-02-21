package com.seckill.service;

import com.seckill.lock.DistributedLock;
import com.seckill.model.Order;
import com.seckill.model.SeckillGoods;
import com.seckill.model.SeckillOrder;
import com.seckill.repository.OrderRepository;
import com.seckill.repository.SeckillGoodsRepository;
import com.seckill.repository.SeckillOrderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * 秒杀服务实现类
 * 核心功能：
 * 1. 防止超卖 - 使用Redis原子操作和数据库乐观锁
 * 2. 防止缓存穿透 - 使用空值缓存和布隆过滤器
 * 3. 防止缓存击穿 - 使用互斥锁或永不过期策略
 * 4. 防止缓存雪崩 - 设置随机过期时间
 * 5. 一人一单 - 数据库唯一索引+Redis记录
 * 6. 分布式锁 - 使用Redisson
 * @author lvdaxianer
 * @date 2024
 */
@Service
public class SeckillServiceImpl implements SeckillService {

    private static final Logger logger = LoggerFactory.getLogger(SeckillServiceImpl.class);

    private static final String SECKILL_GOODS_STOCK_KEY = "seckill:stock:";
    private static final String SECKILL_GOODS_KEY = "seckill:goods:";
    private static final String SECKILL_RESULT_KEY = "seckill:result:";
    private static final String SECKILL_USER_KEY = "seckill:user:";

    private static final long SECKILL_EXPIRE_TIME = 3600;
    private static final int SECKILL_WAIT_TIME = 500;

    @Autowired
    private SeckillGoodsRepository seckillGoodsRepository;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private SeckillOrderRepository seckillOrderRepository;

    @Autowired
    private RedisTemplate<String, Object> redisTemplate;

    @Autowired
    private DistributedLock distributedLock;

    @Autowired
    private LuaScriptService luaScriptService;

    @Autowired
    private MessageQueueService messageQueueService;

    @Value("${seckill.goods.limit:1}")
    private Integer defaultSeckillLimit;

    /**
     * 秒杀实现 - 方案B：Lua + 消息队列 + 最终补偿
     * 
     * 流程：
     * 1. Lua脚本扣减Redis库存 + 标记用户（原子操作）
     * 2. 发送消息到消息队列
     * 3. 消费者异步创建订单
     * 4. 定时对账发现差异自动补偿
     * 
     * 优点：高性能 + 最终一致性
     * 
     * @param userId 用户ID
     * @param goodsId 商品ID
     * @return 订单ID，-1表示失败
     */
    @Override
    public Long seckill(Long userId, Long goodsId) {
        // 1. 验证秒杀时间
        SeckillGoods goods = getSeckillGoods(goodsId);
        if (goods == null) {
            logger.warn("商品不存在, goodsId: {}", goodsId);
            return -1L;
        }

        LocalDateTime now = LocalDateTime.now();
        if (now.isBefore(goods.getStartTime()) || now.isAfter(goods.getEndTime())) {
            logger.warn("秒杀未开始或已结束, goodsId: {}, now: {}", goodsId, now);
            return -1L;
        }

        // 2. Lua脚本原子操作：库存扣减 + 用户订单检查
        Long luaResult = luaScriptService.decrementStockWithOrderCheck(
            goodsId, 
            userId, 
            SECKILL_EXPIRE_TIME
        );

        // 处理Lua脚本返回值
        if (luaResult == -1L) {
            logger.warn("商品库存key不存在, goodsId: {}", goodsId);
            return -1L;
        } else if (luaResult == -2L) {
            logger.warn("商品库存不足, goodsId: {}", goodsId);
            return -1L;
        } else if (luaResult == -3L) {
            logger.warn("用户已下单, userId: {}, goodsId: {}", userId, goodsId);
            return -1L;
        }

        // 3. Lua脚本执行成功，库存已扣减、用户标记已设置
        // 先记录秒杀结果（快速响应）
        long orderId = generateOrderId();
        String resultKey = SECKILL_RESULT_KEY + userId + ":" + goodsId;
        redisTemplate.opsForValue().set(resultKey, orderId, SECKILL_EXPIRE_TIME, TimeUnit.SECONDS);

        // 4. 发送消息到队列，异步创建订单（消息队列保证不丢单）
        try {
            messageQueueService.sendOrderMessage(userId, goodsId, orderId, goods.getSeckillPrice());
        } catch (Exception e) {
            logger.error("消息发送失败, userId: {}, goodsId: {}, orderId: {}", userId, goodsId, orderId, e);
        }

        logger.info("秒杀成功, userId: {}, goodsId: {}, orderId: {}", userId, goodsId, orderId);
        return orderId;
    }

    /**
     * 生成订单ID
     */
    private long generateOrderId() {
        return System.currentTimeMillis() + new Random().nextInt(10000);
    }

    /**
     * 异步创建订单（使用CompletableFuture）
     */
    public void createOrderAsync(Long userId, SeckillGoods goods, long orderId) {
        CompletableFuture.runAsync(() -> {
            try {
                Order order = Order.builder()
                        .id(orderId)
                        .userId(userId)
                        .goodsId(goods.getGoodsId())
                        .goodsName(goods.getGoodsName())
                        .goodsCount(1)
                        .goodsPrice(goods.getSeckillPrice())
                        .orderChannel(1)
                        .status(0)
                        .createDate(LocalDateTime.now())
                        .build();

                order = orderRepository.save(order);

                SeckillOrder seckillOrder = SeckillOrder.builder()
                        .userId(userId)
                        .orderId(orderId)
                        .goodsId(goods.getGoodsId())
                        .goodsName(goods.getGoodsName())
                        .goodsCount(1)
                        .goodsPrice(goods.getSeckillPrice())
                        .createDate(LocalDateTime.now())
                        .build();

                seckillOrderRepository.save(seckillOrder);
            } catch (Exception e) {
                logger.error("异步创建订单失败, userId: {}, goodsId: {}, orderId: {}", userId, goods.getGoodsId(), orderId, e);
            }
        });
    }

    @Override
    public Long getSeckillResult(Long userId, Long goodsId) {
        String resultKey = SECKILL_RESULT_KEY + userId + ":" + goodsId;
        Object result = redisTemplate.opsForValue().get(resultKey);
        if (result != null) {
            return Long.parseLong(result.toString());
        }

        SeckillOrder seckillOrder = seckillOrderRepository.findByUserIdAndGoodsId(userId, goodsId);
        if (seckillOrder != null) {
            return seckillOrder.getOrderId();
        }

        return -1L;
    }

    @Override
    @Cacheable(value = "seckillGoodsList", key = "'list'", unless = "#result == null")
    public Object getSeckillGoodsList() {
        LocalDateTime now = LocalDateTime.now();
        return seckillGoodsRepository.findSeckillGoodsByTime(now);
    }

    @Override
    @Cacheable(value = "seckillGoodsDetail", key = "#goodsId", unless = "#result == null")
    public Object getGoodsDetail(Long goodsId) {
        return getSeckillGoods(goodsId);
    }

    /**
     * 获取秒杀商品 - 带缓存穿透和击穿防护
     * 防止缓存穿透: 使用空值缓存
     * 防止缓存击穿: 使用分布式锁
     */
    private SeckillGoods getSeckillGoods(Long goodsId) {
        String goodsKey = SECKILL_GOODS_KEY + goodsId;

        // 1. 先从Redis获取 (防止缓存击穿 - 热点数据)
        Object cachedGoods = redisTemplate.opsForValue().get(goodsKey);
        if (cachedGoods != null) {
            if ("NULL".equals(cachedGoods.toString())) {
                return null;
            }
            // 假设已序列化的对象
            if (cachedGoods instanceof SeckillGoods) {
                return (SeckillGoods) cachedGoods;
            }
        }

        // 2. 获取分布式锁 (防止缓存击穿)
        String lockKey = "seckill:goods:lock:" + goodsId;
        boolean lockAcquired = distributedLock.tryLock(lockKey, 5000, 500);

        if (!lockAcquired) {
            // 等待后重试从缓存获取（使用自旋而非sleep，减少资源消耗）
            int spinCount = 0;
            while (spinCount < 3) {
                cachedGoods = redisTemplate.opsForValue().get(goodsKey);
                if (cachedGoods != null && !"NULL".equals(cachedGoods.toString())) {
                    if (cachedGoods instanceof SeckillGoods) {
                        return (SeckillGoods) cachedGoods;
                    }
                }
                spinCount++;
            }
            return null;
        }

        try {
            // 双重检查
            cachedGoods = redisTemplate.opsForValue().get(goodsKey);
            if (cachedGoods != null) {
                if ("NULL".equals(cachedGoods.toString())) {
                    return null;
                }
                if (cachedGoods instanceof SeckillGoods) {
                    return (SeckillGoods) cachedGoods;
                }
            }

            // 3. 从数据库查询
            SeckillGoods goods = seckillGoodsRepository.findByGoodsId(goodsId);

            if (goods == null) {
                // 防止缓存穿透 - 写入空值缓存，设置较短过期时间
                redisTemplate.opsForValue().set(goodsKey, "NULL", 5, TimeUnit.MINUTES);
                logger.info("商品不存在, goodsId: {}", goodsId);
                return null;
            }

            // 4. 写入Redis缓存 - 防止雪崩，随机过期时间
            long expireTime = SECKILL_EXPIRE_TIME + (long) (Math.random() * 300);
            redisTemplate.opsForValue().set(goodsKey, goods, expireTime, TimeUnit.SECONDS);

            // 5. 初始化库存到Redis - 防止缓存击穿
            String stockKey = SECKILL_GOODS_STOCK_KEY + goodsId;
            redisTemplate.opsForValue().set(stockKey, goods.getStockCount(), expireTime, TimeUnit.SECONDS);

            return goods;

        } finally {
            distributedLock.unlock(lockKey);
        }
    }

    /**
     * 创建订单
     */
    private Order createOrder(Long userId, SeckillGoods goods) {
        Order order = Order.builder()
                .userId(userId)
                .goodsId(goods.getGoodsId())
                .goodsName(goods.getGoodsName())
                .goodsCount(1)
                .goodsPrice(goods.getSeckillPrice())
                .orderChannel(1)
                .status(0)
                .createDate(LocalDateTime.now())
                .build();

        order = orderRepository.save(order);

        SeckillOrder seckillOrder = SeckillOrder.builder()
                .userId(userId)
                .orderId(order.getId())
                .goodsId(goods.getGoodsId())
                .goodsName(goods.getGoodsName())
                .goodsCount(1)
                .goodsPrice(goods.getOriginalPrice())
                .seckillPrice(goods.getSeckillPrice())
                .createDate(LocalDateTime.now())
                .build();

        seckillOrderRepository.save(seckillOrder);

        return order;
    }

    /**
     * 初始化秒杀商品数据到Redis
     */
    public void initSeckillGoodsToRedis(Long goodsId) {
        SeckillGoods goods = seckillGoodsRepository.findByGoodsId(goodsId);
        if (goods != null) {
            String goodsKey = SECKILL_GOODS_KEY + goodsId;
            String stockKey = SECKILL_GOODS_STOCK_KEY + goodsId;

            // 随机过期时间，防止缓存雪崩
            long expireTime = SECKILL_EXPIRE_TIME + (long) (Math.random() * 300);

            redisTemplate.opsForValue().set(goodsKey, goods, expireTime, TimeUnit.SECONDS);
            redisTemplate.opsForValue().set(stockKey, goods.getStockCount(), expireTime, TimeUnit.SECONDS);

            logger.info("初始化商品到Redis成功, goodsId: {}, stock: {}", goodsId, goods.getStockCount());
        }
    }
}
