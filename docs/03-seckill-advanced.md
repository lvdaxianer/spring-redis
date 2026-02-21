# Redis在秒杀场景的高级应用

> Redis在秒杀等高并发场景下不仅仅用作缓存，还有很多强大的功能。本章节详细介绍Redis在秒杀场景中的10大应用。

---

## 目录

12. [Redis在秒杀场景的高级应用](#12-redis在秒杀场景的高级应用)
    - [12.1 限流](#121-限流)
    - [12.2 计数器](#122-计数器)
    - [12.3 消息队列](#123-消息队列)
    - [12.4 排行榜](#124-排行榜)
    - [12.5 验证码](#125-验证码)
    - [12.6 分布式ID生成](#126-分布式id生成)
    - [12.7 秒杀场景Redis功能汇总](#127-秒杀场景redis功能汇总)

---

## 12. Redis在秒杀场景的高级应用

### 12.1 限流

#### 12.1.1 什么是限流？

**限流** = 限制请求频率

就像景区入口：
- 景区最多同时容纳1000人
- 每分钟只能进100人
- 超过的人请排队/拒绝

#### 12.1.2 限流算法

| 算法 | 原理 | 比喻 | 本项目实现 |
|------|------|------|----------|
| 固定窗口 | 每个时间窗口限制固定数量 | 每小时只能买10件 | 否 |
| 滑动窗口 | 滑动的时间窗口，精确限流 | 任何1小时内只能买10件 | 否 |
| 令牌桶 | 固定速率添加令牌，允许突发 | 景区每分钟放100人进来 | **是** |
| 漏桶 | 固定速率消费请求，均匀流出 | 水龙头滴水，滴速固定 | 否 |

#### 12.1.3 通俗理解

```
令牌桶：
  就像景区检票口：
  - 每分钟放入100个令牌（门票）
  - 有令牌就能进
  - 没令牌就等着
  - 一次能进很多人（突发）
  
漏桶：
  就像漏水的水桶：
  - 不管进来多少水
  - 每分钟只能滴出100滴
  - 均匀流出
```

#### 12.1.4 代码实现

```java
// 位置: service/RateLimitService.java
public boolean tryAcquire(String key, int maxRequests, int timeWindow) {
    // 使用Lua脚本保证原子性（不会被中断）
    String script = 
        "local current = redis.call('incr', KEYS[1]) " +  // 计数器+1
        "if current == 1 then " +                           // 第一次
        "    redis.call('expire', KEYS[1], ARGV[1]) " +      // 设置过期时间
        "end " +
        "if current > tonumber(ARGV[2]) then " +             // 超过限制
        "    return 0 " +                                    // 拒绝
        "end " +
        "return 1";                                          // 允许
    
    // 执行限流
    RedisScript<Long> redisScript = RedisScript.of(script, Long.class);
    Long result = redisTemplate.execute(
        redisScript, 
        Collections.singletonList(key),
        String.valueOf(timeWindow),  // 过期时间
        String.valueOf(maxRequests)  // 最大请求数
    );
    
    return result != null && result == 1;
}
```

### 12.2 计数器

#### 12.2.1 什么是计数器？

统计各种数据：PV、UV、销量、成功率等

#### 12.2.2 实现方式

| 类型 | 使用Redis | 适用场景 | 例子 |
|------|---------|---------|------|
| **PV** | String (INCR) | 页面访问量 | 博物馆进来了1000人 |
| **UV** | Set | 独立访客 | 博物馆进来了500个人（有人反复进出） |
| **HyperLogLog** | HyperLogLog | 海量统计 | 100万人访问，只用12KB内存 |

#### 12.2.3 通俗理解

```
PV（Page View）：
  就像博物馆入口的计数器：
  进来1人 -> +1
  进来1人 -> +1
  进来1人 -> +1
  总数：1000
  
UV（Unique Visitor）：
  就像博物馆发Visitor卡：
  张三领卡 -> 记录张三
  李四领卡 -> 记录李四  
  张三又来了 -> 不记录（已经有了）
  总数：500（不重复）

HyperLogLog：
  就像用一杯水估算游泳池人数：
  - 不需要一个个数
  - 估算很快
  - 有0.81%的误差
  - 内存极少（12KB vs 几百MB）
```

#### 12.2.4 代码实现

```java
// ====== PV统计 ======
// 位置: service/CounterService.java
public long incrementPv(String pageId) {
    String key = PV_KEY + pageId + ":" + getTodayKey();  // 例如: pv:seckill:20240101
    Long count = redisTemplate.opsForValue().increment(key);  // +1
    redisTemplate.expire(key, 7, TimeUnit.DAYS);  // 保留7天
    return count != null ? count : 0;
}

// ====== UV统计（Set自动去重） ======
// 位置: service/CounterService.java
public long addUv(Long userId, String pageId) {
    String key = UV_KEY + pageId + ":" + getTodayKey();
    Long count = redisTemplate.opsForSet().add(key, userId.toString());
    return count != null ? count : 0;
}

// ====== HyperLogLog统计 ======
// 位置: service/CounterService.java
public long getOnlineCount(String activityId) {
    String key = "online:" + activityId;
    Long count = redisTemplate.opsForHyperLogLog().size(key);
    return count != null ? count : 0;
}
```

### 12.3 消息队列

#### 12.3.1 什么是消息队列？

**消息队列** = 异步处理 + 削峰填谷

就像餐厅的**取号机**：
- 100个人同时来吃饭
- 不让大家站着等
- 每个人先取号（进队列）
- 叫号到你了再进去吃（消费）

#### 12.3.2 Redis消息队列对比

| 实现方式 | 原理 | 优点 | 缺点 | 适用场景 |
|---------|------|------|------|---------|
| **List** | LPUSH + RPOP | 简单可靠 | 无广播 | 单消费者 |
| **Pub/Sub** | 发布订阅 | 实时性好 | 无持久化 | 实时通知 |
| **Stream** | 新版消息队列 | 功能完善 | 复杂度高 | 企业级应用 |

#### 12.3.3 通俗理解

```
List队列（取号机）：
  - 取号（RPUSH进队尾）
  - 叫号（LPOP出队头）
  - 顺序服务
  
Pub/Sub（广播）：
  - 电视台直播
  - 所有观众同时收到
  - 但如果没人看，就丢失了
  
Stream（物流系统）：
  - 每个快递有单号
  - 可以追踪到哪了
  - 可以确认收货
```

#### 12.3.4 代码实现

```java
// ====== 消息入队 ======
// 位置: service/MessageQueueService.java
public boolean sendSeckillMessage(Long userId, Long goodsId) {
    String queueKey = QUEUE_KEY + goodsId;
    String message = userId + ":" + goodsId + ":" + System.currentTimeMillis();
    
    Long size = redisTemplate.opsForList().rightPush(queueKey, message);
    return size != null;
}

// ====== 延迟消息队列（Sorted Set实现） ======
// 位置: service/MessageQueueService.java
public void sendDelayMessage(String message, long delayMs) {
    String delayKey = "mq:delay:seckill";
    long executeTime = System.currentTimeMillis() + delayMs;
    
    // score是执行时间戳
    redisTemplate.opsForZSet().add(delayKey, message, executeTime);
}
```

### 12.4 排行榜

#### 12.4.1 什么是排行榜？

展示销售排名、抢购速度排名等

#### 12.4.2 ZSet实现原理

- 每个元素关联一个分数（score）
- 元素按分数排序
- 支持快速插入、删除、查找

#### 12.4.3 通俗理解

> 就像奥运奖牌榜：
> - 谁的分高谁排前面
> - 随时更新，随时查看
> - 第1名是谁一目了然

#### 12.4.4 代码实现

```java
// ====== 更新销量 ======
// 位置: service/RankingService.java
public void incrementGoodsSales(Long goodsId, double increment) {
    String rankingKey = GOODS_RANKING_KEY + "sales";
    // ZSet自动按分数排序
    redisTemplate.opsForZSet().incrementScore(rankingKey, goodsId.toString(), increment);
}

// ====== 获取前N名 ======
// 位置: service/RankingService.java
public Set<Object> getSeckillTopList(int limit) {
    String rankingKey = GOODS_RANKING_KEY + "sales";
    // 倒序获取（分数高的在前）
    return redisTemplate.opsForZSet().reverseRange(rankingKey, 0, limit - 1);
}
```

### 12.5 验证码

#### 12.5.1 什么是验证码？

短信验证码、图形验证码，用于防止恶意刷接口

#### 12.5.2 原理

1. 生成随机验证码（如6位数字）
2. 存储到Redis，设置过期时间（如5分钟）
3. 验证时比对，验证成功后删除

#### 12.5.3 通俗理解

> 就像酒店门卡：
> - 有时间限制（过期失效）
> - 只能用一次（验证后删除）
> - 超过次数锁住

#### 12.5.4 代码实现

```java
// 位置: service/CaptchaService.java:51
public String generateSmsCaptcha(String phone, String ip) {
    // 1. 获取当前IP的锁对象，实现分段锁（不同IP并行，同一IP串行）
    Object lock = ipLocks.computeIfAbsent(ip, k -> new Object());
    
    synchronized (lock) {
        // 2. 检查获取次数（防刷），同一IP每天最多5次
        if (!checkCaptchaCount(ip)) {
            return null;
        }
        
        // 3. 生成6位数字验证码（使用ThreadLocalRandom保证线程安全）
        String captcha = generateCaptcha(6);
        
        // 4. 存Redis，5分钟过期
        String key = CAPTCHA_KEY + "sms:" + phone;
        redisTemplate.opsForValue().set(key, captcha, 5, TimeUnit.MINUTES);
        
        // 5. 更新获取次数
        incrementCaptchaCount(ip);
        
        return captcha;
    }
}
```

**分段锁原理：**
- 使用 `ConcurrentHashMap` 存储每个IP对应的锁对象
- 相同IP获取同一锁对象，实现串行执行
- 不同IP获取不同锁对象，可并行执行
- 相比全局锁，性能更高

### 12.6 分布式ID生成

#### 12.6.1 什么是分布式ID？

分布式系统中，每个订单都需要唯一ID

#### 12.6.2 算法对比

| 算法 | 原理 | 优点 | 缺点 | 本项目 |
|------|------|------|------|--------|
| **Redis INCR** | 原子递增 | 简单高效 | 单点问题 | 是 |
| **雪花算法** | 时间戳+机器ID+序列号 | 高性能 | 需要配置 | 是 |
| **UUID** | 随机字符串 | 本地生成 | 无序且长 | 是 |

#### 12.6.3 通俗理解

```
INCR（叫号机）：
  1号 -> 2号 -> 3号 -> 4号
  简单，保证递增，唯一
  
雪花算法（身份证号）：
  区域(6位) + 生日(8位) + 顺序(4位) + 校验(2位)
  含义丰富，不重复
  
UUID（随机密码）：
  550e8400-e29b-41d4-a716-446655440000
  随机生成，可能重复（概率极低）
```

#### 12.6.4 代码实现

```java
// 方式1: Redis INCR + 时间戳（推荐）
// 位置: service/OrderIdGeneratorService.java:42
public String generateOrderId() {
    // 1. 获取时间戳（毫秒）
    long timestamp = System.currentTimeMillis();
    
    // 2. Redis原子递增获取序列号（每日重置）
    String dateKey = ORDER_ID_KEY + getTodayKey();
    Long sequence = redisTemplate.opsForValue().increment(dateKey);
    
    // 3. 拼接订单号：时间戳 + 业务标识 + 序列号 + 随机数
    int random = ThreadLocalRandom.current().nextInt(100);
    String orderId = String.format("%d1000%09d%02d", timestamp, sequence, random);
    
    return orderId;
}

// 方式2: 雪花算法（高并发推荐）
// 位置: service/OrderIdGeneratorService.java:150
public long generateIdBySnowflake(int dataCenterId, int machineId) {
    // 使用缓存确保同一机器ID组合复用生成器
    String key = dataCenterId + "-" + machineId;
    SnowflakeIdGenerator generator = snowflakeGeneratorCache.computeIfAbsent(
        key, k -> new SnowflakeIdGenerator(dataCenterId, machineId)
    );
    return generator.nextId();
}

// 方式3: UUID（简单场景）
public String generateUuid() {
    return UUID.randomUUID().toString().replace("-", "");
}
```

**三种方式对比：**

| 方式 | 优点 | 缺点 | 适用场景 |
|------|------|------|---------|
| Redis INCR | 简单、有序 | 依赖Redis | 一般订单号 |
| 雪花算法 | 高性能、不依赖Redis | 需要配置机器ID | 高并发分布式 |
| UUID | 本地生成、无依赖 | 无序、字符串较长 | 内部标识 |

### 12.7 秒杀场景Redis功能汇总

| 功能 | 作用 | 使用的数据结构 | 代码文件 |
|------|------|---------------|---------|
| 限流 | 防止系统被高并发击垮 | String (INCR) | `RateLimitService.java` |
| 计数器 | 统计PV、UV、销量等 | String/Set/HyperLogLog | `CounterService.java` |
| 消息队列 | 异步处理、削峰填谷 | Stream | `MessageQueueService.java` + `OrderMessageConsumer.java` |
| 排行榜 | 销售排名、抢购速度 | ZSet | `RankingService.java` |
| 验证码 | 防刷接口、保护系统 | String | `CaptchaService.java` |
| ID生成 | 订单号、唯一标识 | String (INCR) | `OrderIdGeneratorService.java` |
| 缓存 | 商品信息、库存 | String | `SeckillServiceImpl.java` |
| 分布式锁 | 保证原子性操作 | String | `RedissonDistributedLock.java` |

### 12.8 消息队列补偿机制

#### 12.8.1 什么是消息补偿？

消息补偿是指当消息消费者处理失败时，通过一定机制保证消息最终被正确处理。常见方案：
- 死信队列（DLQ）：失败消息进入专门队列，人工处理
- 重试机制：失败消息重新入队，多次重试后仍失败则进入DLQ

#### 12.8.2 本项目实现

```java
// 位置: consumer/OrderMessageConsumer.java
@Component
public class OrderMessageConsumer {

    private static final String STREAM_KEY = "seckill:order:stream";
    private static final String GROUP_NAME = "seckill-group";
    private static final String CONSUMER_NAME = "order-consumer-1";
    private static final String DLQ_KEY = "seckill:order:dlq";

    /**
     * 初始化消费者组并启动监听
     */
    @PostConstruct
    public void init() {
        createConsumerGroup();
        startConsumer();
    }

    /**
     * 处理消息流程：
     * 1. 读取Stream消息
     * 2. 解析消息内容
     * 3. 创建MySQL订单
     * 4. 确认消息（ACK）
     * 5. 失败则发送到死信队列
     */
    private void processMessage(MapRecord<String, Object, Object> message) {
        try {
            // 解析消息
            Map<Object, Object> data = message.getValue();
            Long userId = Long.valueOf(data.get("userId").toString());
            Long goodsId = Long.valueOf(data.get("goodsId").toString());
            Long orderId = Long.valueOf(data.get("orderId").toString());
            BigDecimal seckillPrice = new BigDecimal(data.get("seckillPrice").toString());

            // 创建订单
            Order order = new Order();
            order.setId(orderId);
            order.setUserId(userId);
            order.setGoodsId(goodsId);
            // ... 设置其他字段
            orderRepository.save(order);

            // 确认消息
            redisTemplate.opsForStream().acknowledge(STREAM_KEY, GROUP_NAME, message.getId());

        } catch (Exception e) {
            // 发送消息到死信队列
            sendToDLQ(message, "PROCESS_FAILED");
            // 仍然确认消息，避免重复消费
            redisTemplate.opsForStream().acknowledge(STREAM_KEY, GROUP_NAME, message.getId());
        }
    }

    /**
     * 发送到死信队列
     */
    private void sendToDLQ(MapRecord<String, Object, Object> message, String reason) {
        Map<Object, Object> data = message.getValue();
        data.put("reason", reason);
        data.put("failedTime", System.currentTimeMillis());
        redisTemplate.opsForList().rightPush(DLQ_KEY, data);
    }
}
```

#### 12.8.3 消息流程图

```
┌─────────────────────────────────────────────────────────────────────┐
│                        消息队列补偿流程                                │
└─────────────────────────────────────────────────────────────────────┘

  1. 秒杀请求                                                           │
     ↓                                                                  │
  2. Lua脚本扣库存 + 用户标记                                           │
     ↓                                                                  │
  3. 生成订单ID                                                         │
     ↓                                                                  │
  4. sendOrderMessage() 发送消息到Stream                               │
     ↓                                                                  │
  ┌──────────────────────────────────────────────────────────────────┐  │
  │                    OrderMessageConsumer                          │  │
  │  5. 读取Stream消息                                               │  │
  │     ↓                                                            │  │
  │  6. 解析消息内容 (userId, goodsId, orderId)                     │  │
  │     ↓                                                            │  │
  │  7. 创建MySQL订单                                                │  │
  │     ↓          ↓                                                 │  │
  │   成功         失败                                               │  │
  │     ↓          ↓                                                 │  │
  │  8. ACK确认    9. 发送到DLQ死信队列                            │  │
  └──────────────────────────────────────────────────────────────────┘  │
     ↓                                                                  │
 10. 返回订单ID给用户                                                  │
```

#### 12.8.4 关键点

| 特性 | 说明 |
|------|------|
| **消费者组** | 支持多消费者并行消费，提高处理能力 |
| **消息确认** | 成功处理后ACK，避免重复消费 |
| **死信队列** | 失败消息进入DLQ，便于人工处理 |
| **幂等性** | 数据库唯一索引防止重复创建订单 |

---

[返回目录](./README.md)
