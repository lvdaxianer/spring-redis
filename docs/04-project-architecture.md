# 项目架构与核心知识点

> 本文档详细介绍项目架构、文件说明、核心知识点总结和最佳实践。

---

## 目录

13. [项目架构图](#13-项目架构图)
14. [秒杀项目核心知识点总结](#14-秒杀项目核心知识点总结)

---

## 13. 项目架构图

### 13.1 整体架构

```
                                    ┌─────────────┐
                                    │   前端页面   │
                                    └──────┬──────┘
                                           │
                                    ┌──────▼──────┐
                                    │   Nginx     │  负载均衡
                                    └──────┬──────┘
                                           │
                   ┌───────────────────────┼───────────────────────┐
                   │                       │                       │
            ┌──────▼──────┐        ┌──────▼──────┐        ┌──────▼──────┐
            │  Spring     │        │  Spring     │        │  Spring     │
            │  应用实例1  │        │  应用实例2  │        │  应用实例3  │
            └──────┬──────┘        └──────┬──────┘        └──────┬──────┘
                   │                       │                       │
                   └───────────────────────┼───────────────────────┘
                                            │
                           ┌────────────────┼────────────────┐
                           │                │                │
                    ┌──────▼──────┐  ┌──────▼──────┐  ┌──────▼──────┐
                    │    Redis     │  │    Redis     │  │    Redis     │
                    │  (缓存/锁)   │  │   (从节点)   │  │   (从节点)   │
                    └─────────────┘  └──────────────┘  └──────────────┘
                           │
                    ┌──────▼──────┐
                    │   MySQL     │
                    │  (数据库)    │
                    └─────────────┘
```

### 13.2 秒杀流程

```
用户请求 -> 限流检查 -> 分布式锁 -> Redis库存扣减 -> 创建订单 -> 返回结果
                          ↓
                  (防止超卖、保证原子性)
```

### 13.3 项目文件说明

| 文件 | 作用 | 涉及知识点 |
|------|------|-----------|
| `docker-compose.yml` | Redis服务配置 | 持久化、内存淘汰 |
| `config/RedisConfig.java` | RedisTemplate配置 | 数据结构 |
| `config/RedissonConfig.java` | 分布式锁配置 | 分布式锁 |
| `lock/DistributedLock.java` | 分布式锁接口 | 分布式锁 |
| `lock/RedissonDistributedLock.java` | 分布式锁实现 | 分布式锁 |
| `service/SeckillServiceImpl.java` | 核心业务逻辑 | 缓存问题、管道 |
| `service/CachePreheatService.java` | 缓存预热 | 缓存预热 |
| `service/RateLimitService.java` | 限流服务 | 限流算法 |
| `service/CounterService.java` | 计数器服务 | PV/UV/HyperLogLog |
| `service/MessageQueueService.java` | 消息队列服务 | 削峰填谷 |
| `service/RankingService.java` | 排行榜服务 | ZSet有序集合 |
| `service/CaptchaService.java` | 验证码服务 | 防刷 |
| `service/OrderIdGeneratorService.java` | 订单号生成 | 分布式ID |
| `util/RedisUtil.java` | Redis工具类 | 管道、事务 |
| `test/SeckillServiceTest.java` | 单元测试 | 测试 |
| `test/SeckillServiceIntegrationTest.java` | 集成测试 | 真实环境测试 |

### 13.4 Redis Key设计

| Key | 类型 | 说明 | 代码位置 |
|-----|------|------|---------|
| `seckill:goods:{goodsId}` | String | 秒杀商品信息 | `SeckillServiceImpl.java` |
| `seckill:stock:{goodsId}` | String | 商品库存 | `SeckillServiceImpl.java` |
| `seckill:user:{userId}:{goodsId}` | String | 用户订单标记 | `SeckillServiceImpl.java` |
| `seckill:result:{userId}:{goodsId}` | String | 秒杀结果 | `SeckillServiceImpl.java` |
| `lock:{key}` | String | 分布式锁 | `RedissonDistributedLock.java` |

---

## 14. 秒杀项目核心知识点总结

> 本章节总结了秒杀系统的核心知识点、常见问题和最佳实践，是项目开发的关键参考指南。

### 14.1 秒杀系统核心流程

```
用户请求 -> 限流检查 -> 验证码 -> Lua脚本扣库存 -> 消息队列 -> MySQL订单
   ↓            ↓          ↓            ↓              ↓           ↓
  1.拦截无效  2.过滤刷子  3.防止机器  4.原子扣减    5.异步解耦    6.持久化
              请求       
```

### 14.2 秒杀系统8大核心问题

| 序号 | 问题 | 解决方案 | 代码位置 |
|------|------|---------|---------|
| 1 | **超卖** | Lua脚本原子扣减库存 | `LuaScriptService.java` |
| 2 | **一人多单** | Lua脚本原子标记用户 | `LuaScriptService.java` |
| 3 | **重复提交** | Token机制防重复 | `SeckillController.java` |
| 4 | **接口刷请求** | 限流（IP+用户） | `RateLimitService.java` |
| 5 | **下单失败** | 消息队列补偿 | `MessageQueueService.java` |
| 6 | **订单超时** | 定时释放库存 | `OrderTimeoutService.java` |
| 7 | **数据一致性** | 定时对账+自动补偿 | `DataConsistencyService.java` |
| 8 | **响应速度** | 异步下单 | `SeckillServiceImpl.java` |

### 14.3 库存扣减方案详解

#### 14.3.1 方案B：Lua + 消息队列 + 最终补偿（推荐）

本项目采用方案B，充分利用Redis高性能和最终一致性：

```java
// 位置: SeckillServiceImpl.java
public Long seckill(Long userId, Long goodsId) {
    // 1. Lua脚本原子操作：库存扣减 + 用户订单检查
    Long luaResult = luaScriptService.decrementStockWithOrderCheck(
        goodsId, userId, SECKILL_EXPIRE_TIME
    );
    
    // 2. 返回订单ID（快速响应）
    long orderId = generateOrderId();
    
    // 3. 发送消息到队列，异步创建订单
    messageQueueService.sendOrderMessage(userId, goodsId, orderId, price);
    
    return orderId;
}
```

**流程图：**

```
┌─────────────────────────────────────────────────────────────────────────┐
│                    方案B：Lua + 消息队列 + 最终补偿                       │
└─────────────────────────────────────────────────────────────────────────┘

  用户请求
     ↓
  ┌──────────────────────────────────────────────────────────────────┐
  │  1. Lua脚本扣减Redis库存 + 标记用户（原子操作）                   │
  │     - Redis: stock:2001 = 99                                    │
  │     - Redis: user:1001:2001 = 1                                 │
  └──────────────────────────────────────────────────────────────────┘
     ↓
  ┌──────────────────────────────────────────────────────────────────┐
  │  2. 发送消息到Redis Stream                                        │
  │     - orderId, userId, goodsId, price                             │
  └──────────────────────────────────────────────────────────────────┘
     ↓
  ┌──────────────────────────────────────────────────────────────────┐
  │  3. OrderMessageConsumer消费消息                                  │
  │     - 创建MySQL订单                                               │
  └──────────────────────────────────────────────────────────────────┘
     ↓
  ┌──────────────────────────────────────────────────────────────────┐
  │  4. DataConsistencyService定时对账（每5分钟）                     │
  │     - 检查Redis库存 vs 数据库订单数量                              │
  │     - 发现差异自动修复                                            │
  └──────────────────────────────────────────────────────────────────┘
```

**优点：**
- 高性能：Redis内存操作，响应快速
- 原子性：Lua脚本保证库存扣减原子性
- 最终一致性：定时对账保证数据最终一致
- 削峰填谷：消息队列异步处理

#### 14.3.2 定时对账补偿机制

```java
// 位置: service/DataConsistencyService.java
@Scheduled(fixedRate = 300000)  // 每5分钟执行
public void checkDataConsistency() {
    // 1. 检查Redis库存与实际订单数量是否一致
    checkAndFixStockConsistency();
    
    // 2. 检查Redis用户订单标记与数据库是否一致
    checkAndFixUserOrderConsistency();
    
    // 3. 检查商品库存是否需要同步到Redis
    syncGoodsToRedis();
}
```

**对账修复逻辑：**

```
Redis库存 = 初始库存 - 数据库订单数量

如果发现不一致：
- 原因：消息消费失败/订单创建失败
- 修复：将Redis库存调整为正确值
```

#### 14.3.3 数据不一致场景及处理

| 场景 | 原因 | 处理方式 |
|------|------|---------|
| Redis库存 > 实际订单数 | 订单创建失败 | 定时对账修复Redis |
| Redis库存 < 实际订单数 | Redis扣减失败 | 定时对账修复Redis |
| Redis标记丢失 | Redis重启 | 定时对账重新标记 |

#### 14.3.4 方案对比

| 方案 | 原理 | 优点 | 缺点 | 适用场景 |
|------|------|------|------|---------|
| **方案A：先DB后Redis** | DB事务+分布式锁 | 强一致性 | 性能差、串行 | 低并发 |
| **方案B：Lua+消息队列** | Redis原子+最终补偿 | 高性能 | 存在延迟 | **高并发推荐** |

### 14.3 关键代码实现

#### 14.3.1 Lua脚本原子扣减库存 + 一人一单

```java
// Lua脚本：同时完成库存扣减和用户标记
String script = 
    "local stock = redis.call('get', KEYS[1]) " +  // 获取库存
    "if stock == false then return -1 end " +      // 库存不存在
    "if tonumber(stock) <= 0 then return -2 end " + // 库存不足
    "if redis.call('exists', KEYS[2]) == 1 then " +  // 用户已下单
    "    return -3 " +                                 // 返回-3
    "end " +
    "redis.call('decr', KEYS[1]) " +                  // 扣库存
    "redis.call('set', KEYS[2], '1', 'EX', ARGV[1]) " + // 标记用户
    "return 1";                                        // 成功
```

**返回值说明：**
- `-1`: 库存key不存在
- `-2`: 库存不足
- `-3`: 用户已下单
- `1`: 扣减成功

#### 14.3.2 限流实现

```java
// 基于IP限流：每个IP每秒最多10次请求
rateLimitService.tryAcquireByIp(ip, 10, 1);

// 基于用户限流：每个用户每秒最多20次请求
rateLimitService.tryAcquireByUser(userId, 20, 1);
```

#### 14.3.3 防重复提交Token

```java
// 1. 获取Token
@GetMapping("/token/{goodsId}")
public Result<String> getSubmitToken(@PathVariable Long goodsId, @RequestParam Long userId) {
    String token = UUID.randomUUID().toString();
    redisTemplate.opsForValue().set("seckill:submit:token:" + userId + ":" + goodsId, token, 30, TimeUnit.SECONDS);
    return Result.success(token);
}

// 2. 提交时验证Token
@PostMapping("/{goodsId}")
public Result<Long> seckill(..., @RequestParam String token) {
    String tokenKey = "seckill:submit:token:" + userId + ":" + goodsId;
    Object savedToken = redisTemplate.opsForValue().getAndDelete(tokenKey);
    if (savedToken == null || !savedToken.toString().equals(token)) {
        return Result.error("请勿重复提交");
    }
    // 执行秒杀...
}
```

### 14.4 秒杀系统最佳实践

#### 14.4.1 为什么不用分布式锁？

| 方案 | 性能 | 复杂度 | 适用场景 |
|------|------|--------|---------|
| **分布式锁** | 差（串行） | 简单 | 低并发 |
| **Lua脚本** | 好（并发） | 中等 | 高并发 ✅ |

**原因：**
- 分布式锁会将所有请求串行化
- Lua脚本在Redis端原子执行，天然支持并发
- 库存扣减是纯内存操作，Lua脚本更快

#### 14.4.2 为什么先返回订单ID再异步创建订单？

```java
public Long seckill(Long userId, Long goodsId) {
    // 1. Lua脚本扣库存 + 标记用户（原子操作）
    
    // 2. 立即返回订单ID（用户体验好）
    long orderId = generateOrderId();
    redisTemplate.opsForValue().set(resultKey, orderId, ...);
    
    // 3. 异步创建MySQL订单（不阻塞响应）
    messageQueueService.sendOrderMessage(...);
    
    return orderId;
}
```

**优势：**
- 用户快速收到响应
- 减少数据库压力
- 异步处理更稳定

#### 14.4.3 数据一致性保证

```
Redis库存 = 初始库存 - 订单数量

定时任务（每5分钟）检查：
1. Redis库存 vs 数据库订单数量
2. Redis用户标记 vs 数据库秒杀订单
3. 商品缓存是否同步
```

### 14.5 常见问题解答

#### Q1: 如何防止库存变成负数？

**方案：Lua脚本原子操作**
```lua
if tonumber(stock) <= 0 then
    return -2  -- 库存不足时不执行decr
end
redis.call('decr', stockKey)  -- 扣减
```

#### Q2: 如何保证一人一单？

**方案1: Lua脚本（推荐）**
```lua
if redis.call('exists', userKey) == 1 then
    return -3  -- 用户已下单
end
redis.call('set', userKey, '1')
```

**方案2: 分段锁**
```java
// 锁的key改为用户维度
String lockKey = "seckill:user:lock:" + userId + ":" + goodsId;
```

#### Q3: 订单创建失败怎么办？

**方案：消息队列补偿**
```java
// 发送消息到队列
messageQueueService.sendOrderMessage(userId, goodsId, orderId, price);

// 消费者处理，失败则回滚库存
catch (Exception e) {
    luaScriptService.rollbackStock(goodsId);
    luaScriptService.rollbackUserOrder(userId, goodsId);
}
```

#### Q4: 超时未支付订单如何处理？

**方案：定时任务**
```java
@Scheduled(fixedRate = 60000)  // 每分钟执行
public void checkTimeoutOrders() {
    LocalDateTime timeoutTime = LocalDateTime.now().minusMinutes(15);
    List<Order> timeoutOrders = orderRepository.findByStatusAndCreateDateBefore(0, timeoutTime);
    
    for (Order order : timeoutOrders) {
        // 释放库存
        luaScriptService.rollbackStock(order.getGoodsId());
        // 标记订单已取消
        order.setStatus(3);
    }
}
```

### 14.6 核心Key设计

| Key | 类型 | 说明 | 示例 |
|-----|------|------|------|
| `seckill:stock:{goodsId}` | String | 商品库存 | 100 |
| `seckill:goods:{goodsId}` | String | 商品信息 | JSON |
| `seckill:user:{userId}:{goodsId}` | String | 用户订单标记 | 1 |
| `seckill:result:{userId}:{goodsId}` | String | 秒杀结果 | orderId |
| `rate:limit:ip:{ip}` | String | IP限流 | count |
| `rate:limit:user:{userId}` | String | 用户限流 | count |
| `seckill:submit:token:{userId}:{goodsId}` | String | 防重复Token | uuid |

### 14.7 压测建议

```bash
# 使用wrk进行压测
wrk -t12 -c400 -d10s http://localhost:8080/seckill/2001?userId=1001

# 参数说明
# -t12: 12个线程
# -c400: 400个连接
# -d10s: 持续10秒
```

### 14.8 性能优化建议

1. **预热库存**：秒杀开始前将库存加载到Redis
2. **减少网络延迟**：Redis和应用部署在同一机器
3. **使用连接池**：复用Redis连接
4. **批量处理**：使用Pipeline减少网络往返
5. **CDN加速**：静态资源使用CDN

---

[返回目录](./README.md)
