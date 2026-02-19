# Spring Redis 电商秒杀系统

基于 Spring Boot + Redis 实现的电商秒杀系统，解决高并发场景下的各种问题。

## 技术栈

- Spring Boot 2.7.18
- Spring Data JPA
- Spring Data Redis
- Redisson (分布式锁)
- MySQL 8.0
- Redis 7.x

## 核心功能实现

### 1. 防止超卖

**问题描述**: 多个用户同时抢购同一商品，可能导致库存变为负数。

**解决方案**:
- Redis 原子操作 `DECR` 扣减库存
- 数据库乐观锁 (版本号)
- 库存预扣减，失败回滚

```java
// Redis原子操作扣减库存
Long remainingStock = redisTemplate.opsForValue().decrement(stockKey);
if (remainingStock == null || remainingStock < 0) {
    // 库存不足，回滚Redis
    redisTemplate.opsForValue().increment(stockKey);
    return -1L;
}
```

### 2. 应对秒杀高并发

**解决方案**:
- 预加载库存到 Redis
- 请求削峰填谷 (消息队列)
- 页面静态化 (CDN)
- 限流 (令牌桶/漏桶)

### 3. 防止缓存穿透

**问题描述**: 查询不存在的数据，大量请求直接打到数据库。

**解决方案**:
- 空值缓存 (NULL)
- 布隆过滤器

```java
// 不存在的商品写入空值缓存
if (goods == null) {
    redisTemplate.opsForValue().set(goodsKey, "NULL", 5, TimeUnit.MINUTES);
    return null;
}
```

### 4. 防止缓存击穿

**问题描述**: 热点key过期瞬间，大量请求涌入数据库。

**解决方案**:
- 分布式锁 (Redisson)
- 永不过期策略 (逻辑过期)

```java
// 使用分布式锁保证热点数据只查询一次数据库
String lockKey = "seckill:goods:lock:" + goodsId;
boolean lockAcquired = distributedLock.tryLock(lockKey, 5000, 500);
```

### 5. 防止缓存雪崩

**问题描述**: 大量缓存同时过期，导致数据库压力激增。

**解决方案**:
- 随机过期时间
- 永不过期策略
- Redis 集群

```java
// 随机过期时间，防止雪崩
long expireTime = SECKILL_EXPIRE_TIME + (long) (Math.random() * 300);
redisTemplate.opsForValue().set(goodsKey, goods, expireTime, TimeUnit.SECONDS);
```

### 6. 一人一单

**问题描述**: 同一用户只能购买一次秒杀商品。

**解决方案**:
- Redis 记录用户订单
- 数据库唯一索引

```java
// Redis层检查
String userOrderKey = SECKILL_USER_KEY + userId + ":" + goodsId;
Boolean userOrderExists = redisTemplate.hasKey(userOrderKey);

// 数据库层检查
SeckillOrder existingOrder = seckillOrderRepository.findByUserIdAndGoodsId(userId, goodsId);
```

### 7. 分布式锁

**问题描述**: 多节点部署时，需要保证原子性操作。

**解决方案**: 使用 Redisson 实现分布式锁

```java
// 获取分布式锁
String lockKey = "seckill:lock:" + goodsId;
boolean lockAcquired = distributedLock.tryLock(lockKey, SECKILL_EXPIRE_TIME, SECKILL_WAIT_TIME);

try {
    // 执行业务逻辑
} finally {
    distributedLock.unlock(lockKey);
}
```

### 8. 缓存预热

**问题描述**: 秒杀活动开始前，需要将热点数据提前加载到缓存。

**解决方案**:
- 定时预热 (每5分钟)
- 手动触发预热
- 秒杀开始前集中预热

```java
@Scheduled(fixedRate = 5 * 60 * 1000)
public void preheatCache() {
    // 将即将开始和正在进行的秒杀商品预热到Redis
}
```

### 9. 缓存与数据库一致性

**问题描述**: 缓存和数据库数据不一致。

**解决方案**: 延迟双删

```java
// 延迟双删
public void delayedDoubleDelete(String key, Runnable dbUpdate, long delayMs) {
    // 1. 删除缓存
    redisTemplate.delete(key);
    // 2. 更新数据库
    dbUpdate.run();
    // 3. 延迟删除缓存
    new Thread(() -> {
        Thread.sleep(delayMs);
        redisTemplate.delete(key);
    }).start();
}
```

### 10. 管道优化 (Pipeline)

**问题描述**: 大量Redis操作时，网络往返延迟影响性能。

**解决方案**: 使用Pipeline批量执行命令

```java
// 管道批量操作
redisTemplate.executePipelined(new SessionCallback<Object>() {
    @Override
    public Object execute(RedisOperations operations) {
        operations.opsForValue().set(key1, value1);
        operations.opsForValue().set(key2, value2);
        operations.opsForValue().set(key3, value3);
        return null;
    }
});
```

### 11. 大Key优化

**问题描述**: 过大的Key会影响Redis性能。

**解决方案**:
- 避免存储过大的对象
- 渐进式删除大Key
- 监控报警

```java
// 渐进式删除大Key
public void gradualDelete(String key) {
    new Thread(() -> {
        redisTemplate.delete(key);
    }).start();
}
```

### 12. Redis内存淘汰策略

**问题描述**: 内存不足时的数据处理策略。

**解决方案**: 配置合适的淘汰策略

```yaml
# docker-compose.yml 配置
command: redis-server --maxmemory-policy allkeys-lru --appendonly yes
```

推荐策略: `allkeys-lru` (最近最少使用)

## 项目结构

```
src/
├── main/
│   ├── java/com/seckill/
│   │   ├── config/           # 配置类
│   │   │   ├── RedisConfig.java
│   │   │   └── RedissonConfig.java
│   │   ├── controller/       # 控制器
│   │   │   ├── SeckillController.java
│   │   │   └── Result.java
│   │   ├── lock/              # 分布式锁
│   │   │   ├── DistributedLock.java
│   │   │   └── RedissonDistributedLock.java
│   │   ├── model/             # 实体类
│   │   │   ├── SeckillGoods.java
│   │   │   ├── Order.java
│   │   │   └── SeckillOrder.java
│   │   ├── repository/        # 数据访问层
│   │   ├── service/           # 业务逻辑
│   │   │   ├── SeckillService.java
│   │   │   ├── SeckillServiceImpl.java
│   │   │   └── CachePreheatService.java
│   │   ├── util/              # 工具类
│   │   │   └── RedisUtil.java
│   │   └── SeckillApplication.java
│   └── resources/
│       └── application.yml
└── test/
    └── java/com/seckill/service/
        └── SeckillServiceTest.java
```

## Redis Key 设计

| Key 格式 | 说明 |
|---------|------|
| `seckill:goods:{goodsId}` | 秒杀商品信息 |
| `seckill:stock:{goodsId}` | 秒杀商品库存 |
| `seckill:user:{userId}:{goodsId}` | 用户订单记录 |
| `seckill:result:{userId}:{goodsId}` | 秒杀结果 |
| `lock:{key}` | 分布式锁 |

## 快速开始

### 1. 启动 Redis

```bash
# 使用 docker-compose 启动
docker-compose up -d

# 或手动启动
docker run -d --name redis -p 6380:6379 redis:7-alpine --maxmemory-policy allkeys-lru --appendonly yes
```

### 2. 配置 MySQL

```yaml
# application.yml
spring:
  datasource:
    url: jdbc:mysql://localhost:3306/seckill_db
    username: root
    password: root
```

### 3. 启动应用

```bash
mvn spring-boot:run
```

### 4. 接口调用

```bash
# 获取秒杀商品列表
GET /seckill/list

# 获取商品详情
GET /seckill/detail/{goodsId}

# 执行秒杀
POST /seckill/{goodsId}?userId={userId}

# 查询秒杀结果
GET /seckill/result/{goodsId}?userId={userId}
```

## 测试

```bash
# 运行单元测试
mvn test

# 运行特定测试类
mvn test -Dtest=SeckillServiceTest
```

## 单元测试覆盖

- testPreventOversell_StockZero: 防止超卖-库存为0
- testPreventOversell_StockSufficient: 防止超卖-库存充足
- testOnePersonOneOrder_DuplicateOrder: 一人一单-重复订单
- testInitGoodsToRedis: 初始化商品到Redis
- testGetSeckillResult_Exists: 获取秒杀结果-存在
- testGetSeckillResult_NotExists: 获取秒杀结果-不存在
- testDistributedLock_AcquireFailed: 分布式锁-获取失败
- testSeckillTime_NotStarted: 秒杀时间-未开始
- testSeckillTime_Ended: 秒杀时间-已结束
- testOnePersonOneOrder_DbRecordExists: 一人一单-数据库记录存在

## 注意事项

1. **Redis 连接**: 确保 Redis 已正确配置并启动
2. **数据库初始化**: JPA 会自动创建表结构
3. **分布式锁超时**: 根据业务设置合理的锁超时时间
4. **库存预热**: 建议在秒杀开始前预热库存到 Redis
5. **内存淘汰策略**: 生产环境建议使用 `allkeys-lru`

## 扩展建议

1. 添加消息队列 (RabbitMQ/Kafka) 异步处理订单
2. 使用 Lua 脚本保证 Redis 原子性
3. 添加限流组件 (Sentinel/Guava RateLimiter)
4. 前后端分离，添加验证码防刷
5. 使用 Redis 哨兵或集群模式保证高可用
