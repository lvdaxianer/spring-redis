# Spring Redis 电商秒杀系统

> 这是一份让小白也能看懂Redis的实战教程，通过电商秒杀场景来讲解Redis的核心知识点。

## 目录

1. [Redis是什么？](#1-redis是什么)
2. [Redis数据结构](#2-redis数据结构)
3. [Redis持久化](#3-redis持久化)
4. [Redis过期策略与内存淘汰](#4-redis过期策略与内存淘汰)
5. [Redis事务](#5-redis事务)
6. [Redis分布式锁](#6-redis分布式锁)
7. [Redis缓存问题](#7-redis缓存问题)
8. [Redis管道Pipeline](#8-redis管道pipeline)
9. [Redis主从复制](#9-redis主从复制)
10. [Redis哨兵与集群](#10-redis哨兵与集群)
11. [项目架构图](#11-项目架构图)

---

## 1. Redis是什么？

### 1.1 概念
Redis（Remote Dictionary Server）是一个开源的内存数据结构存储系统，可以用作数据库、缓存和消息队列。

### 1.2 为什么使用Redis？
- **速度快**：数据存在内存中，读取速度可达10万次/秒
- **支持多种数据结构**：String、Hash、List、Set、ZSet
- **支持事务**：可以原子性地执行多个命令
- **支持主从复制**：实现数据备份和高可用
- **支持集群**：支持水平扩展

### 1.3 应用场景
- 缓存热点数据
- 分布式锁
- 消息队列
- 计数器
- 排行榜
- 限流

### 1.4 本项目位置
```
docker-compose.yml  # Redis服务配置
```

---

## 2. Redis数据结构

### 2.1 概念
Redis提供了5种基础数据结构，每种数据结构适用于不同的场景。

### 2.2 常用数据结构

| 数据结构 | 说明 | 适用场景 | 本项目使用位置 |
|---------|------|---------|--------------|
| String | 字符串，最简单的类型 | 缓存、计数器、分布式锁 | `RedisConfig.java` |
| Hash | 哈希表，适合存储对象 | 存储对象、购物车 | 本项目未使用 |
| List | 列表，有序可重复 | 消息队列、分页 | 本项目未使用 |
| Set | 集合，无序不重复 | 标签、好友关系 | 本项目未使用 |
| ZSet | 有序集合，可排序 | 排行榜、权重队列 | 本项目未使用 |

### 2.3 代码示例

```java
// 本项目中使用String类型存储商品信息
// 位置: SeckillServiceImpl.java:102
String stockKey = "seckill:stock:" + goodsId;
redisTemplate.opsForValue().set(stockKey, goods.getStockCount());

// 使用Hash存储订单信息（示例）
// 位置: RedisUtil.java
redisTemplate.opsForHash().put(orderKey, "userId", userId);
```

### 2.4 通俗理解
- **String**：就像一个箱子，可以放任何东西（数字、字符串、JSON）
- **Hash**：就像一个柜子，有很多小格子，每个格子都有名字
- **List**：就像一串珠子，有头有尾，可以往两边加珠子
- **Set**：就像一个集合，进去过的珠子不能再进去
- **ZSet**：就像一个排行榜，按分数排序

---

## 3. Redis持久化

### 3.1 概念
Redis数据存储在内存中，需要将数据保存到磁盘，防止数据丢失。

### 3.2 持久化方式

| 方式 | 说明 | 优点 | 缺点 | 本项目配置 |
|------|------|------|------|-----------|
| RDB | 定时快照 | 恢复快，文件小 | 可能丢失最后修改的数据 | docker-compose.yml |
| AOF | 追加日志 | 数据完整性高 | 文件大，恢复慢 | docker-compose.yml |

### 3.3 本项目配置

```yaml
# docker-compose.yml
command: redis-server --maxmemory-policy allkeys-lru --appendonly yes --save 60 1 --save 300 10
```

**配置说明：**
- `--appendonly yes`：开启AOF持久化
- `--save 60 1`：60秒内有1次写操作就保存RDB
- `--save 300 10`：300秒内有10次写操作就保存RDB

### 3.4 通俗理解
- **RDB**：就像截图，把内存中的数据"拍照"保存下来
- **AOF**：就像写日记，把每一步操作都记录下来

---

## 4. Redis过期策略与内存淘汰

### 4.1 过期策略
当设置Redis key的过期时间后，Redis会采用以下策略删除过期key：

| 策略 | 说明 | 优点 | 缺点 |
|------|------|------|------|
| 定时删除 | 设置定时器，时间到了就删除 | 内存及时释放 | CPU占用高 |
| 惰性删除 | 获取key时检查，过期就删除 | CPU友好 | 过期key占用内存 |
| 定期删除 | 定期抽查删除 | 平衡方案 | 需要合理配置 |

**本项目使用：惰性删除 + 定期删除的组合**

### 4.2 内存淘汰策略
当Redis内存不足时，需要删除部分数据。

| 策略 | 说明 | 适用场景 |
|------|------|---------|
| noeviction | 不淘汰，返回错误 | 不推荐 |
| volatile-lru | 只淘汰设置了过期时间的key，用LRU算法 | 缓存场景 |
| allkeys-lru | 所有key都用LRU算法淘汰 | **本项目使用** |
| volatile-random | 随机淘汰有过期时间的key | 不推荐 |
| allkeys-random | 随机淘汰所有key | 不推荐 |
| volatile-ttl | 淘汰TTL最小的key | 不推荐 |

### 4.3 代码位置
```java
// 位置: docker-compose.yml
command: redis-server --maxmemory-policy allkeys-lru
```

### 4.4 通俗理解
- **过期策略**：就像食品保质期管理
  - 定时删除 = 超市员工定期检查过期食品
  - 惰性删除 = 顾客买食品时看保质期
  - 定期删除 = 每天打烊前检查
  
- **内存淘汰策略**：就像冰箱装满了要扔东西
  - LRU = 扔掉最久没用的
  - Random = 随机扔
  - TTL = 扔掉即将过期的

---

## 5. Redis事务

### 5.1 概念
Redis事务可以一次性执行多条命令，事务中的命令要么全部执行，要么都不执行。

### 5.2 事务命令

| 命令 | 说明 |
|------|------|
| MULTI | 开启事务 |
| EXEC | 执行事务 |
| DISCARD | 取消事务 |
| WATCH | 监视key，事务开始前检查 |

### 5.3 本项目使用
```java
// 位置: RedisUtil.java:94
// 使用WATCH实现乐观锁
redisTemplate.watch(key);
redisTemplate.execute(new SessionCallback<Object>() {
    @Override
    public Object execute(RedisOperations operations) {
        operations.multi();
        updateFun.run();
        return operations.exec();  // 如果key被修改，exec返回null
    }
});
```

### 5.4 通俗理解
- **事务**：就像买电影票，选座->锁座->支付->出票，要么全成功，要么全失败
- **乐观锁**：就像抢票时不断刷新，看到有票就立刻抢

---

## 6. Redis分布式锁

### 6.1 什么是分布式锁？
在分布式系统中，多个服务可能同时访问同一个资源，需要用锁来保证同一时间只有一个服务能访问。

### 6.2 本项目实现

#### 6.2.1 接口定义
```java
// 位置: lock/DistributedLock.java:16
public interface DistributedLock {
    boolean tryLock(String lockKey, long expireTime);
    boolean tryLock(String lockKey, long expireTime, long waitTime);
    boolean unlock(String lockKey);
}
```

#### 6.2.2 Redisson实现
```java
// 位置: lock/RedissonDistributedLock.java:28
@Override
public boolean tryLock(String lockKey, long expireTime, long waitTime) {
    String fullKey = LOCK_PREFIX + lockKey;
    RLock lock = redissonClient.getLock(fullKey);
    try {
        return lock.tryLock(waitTime, expireTime, TimeUnit.MILLISECONDS);
    } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        return false;
    }
}
```

#### 6.2.3 业务中使用
```java
// 位置: SeckillServiceImpl.java:91
String lockKey = "seckill:lock:" + goodsId;
boolean lockAcquired = distributedLock.tryLock(lockKey, SECKILL_EXPIRE_TIME, SECKILL_WAIT_TIME);

if (!lockAcquired) {
    return 0L;  // 获取锁失败，返回排队中
}

try {
    // 执行业务逻辑（库存扣减、订单创建等）
} finally {
    distributedLock.unlock(lockKey);  // 释放锁
}
```

### 6.3 分布式锁要点
1. **原子性**：获取锁和释放锁必须是原子操作
2. **可重入**：同一线程可以多次获取锁
3. **过期时间**：设置锁的自动过期，防止死锁
4. **公平性**：按照请求顺序获取锁（可选）

### 6.4 通俗理解
- **场景**：就像公共厕所的锁，一个人进去了就锁门，出来了就开锁
- **分布式锁**：就像在商场的每个楼层都有人排队，只有一个人能进同一个坑位

---

## 7. Redis缓存问题

### 7.1 缓存穿透

#### 7.1.1 问题描述
查询一个不存在的数据，每次都要查数据库，数据库压力很大。

```
用户请求 -> Redis(没有) -> 数据库(没有) -> 返回空
          ↓
      大量请求 -> 数据库 -> 崩溃
```

#### 7.1.2 解决方案：空值缓存
```java
// 位置: SeckillServiceImpl.java:233
if (goods == null) {
    // 防止缓存穿透 - 写入空值缓存，设置较短过期时间
    redisTemplate.opsForValue().set(goodsKey, "NULL", 5, TimeUnit.MINUTES);
    return null;
}
```

#### 7.1.3 补充方案：布隆过滤器
使用布隆过滤器判断数据是否存在，不存在直接返回。

### 7.2 缓存击穿

#### 7.2.1 问题描述
某个热点key过期瞬间，大量请求涌入数据库。

```
热点key过期瞬间
     ↓
大量请求 -> Redis(没有) -> 数据库 -> 崩溃
```

#### 7.2.2 解决方案：分布式锁
```java
// 位置: SeckillServiceImpl.java:208
// 使用分布式锁保证热点数据只查询一次数据库
String lockKey = "seckill:goods:lock:" + goodsId;
boolean lockAcquired = distributedLock.tryLock(lockKey, 5000, 500);

if (!lockAcquired) {
    // 等待后重试从缓存获取
    Thread.sleep(100);
    cachedGoods = redisTemplate.opsForValue().get(goodsKey);
}
```

### 7.3 缓存雪崩

#### 7.3.1 问题描述
大量缓存同时过期，导致数据库压力激增。

```
大量缓存同时过期
     ↓
大量请求 -> Redis(没有) -> 数据库 -> 崩溃
```

#### 7.3.2 解决方案：随机过期时间
```java
// 位置: SeckillServiceImpl.java:237
// 随机过期时间，防止缓存雪崩
long expireTime = SECKILL_EXPIRE_TIME + (long) (Math.random() * 300);
redisTemplate.opsForValue().set(goodsKey, goods, expireTime, TimeUnit.SECONDS);
```

#### 7.3.3 其他方案
- Redis集群
- 永不过期策略
- 定时刷新缓存

### 7.4 通俗理解

| 问题 | 比喻 | 解决方案 |
|------|------|---------|
| 缓存穿透 | 查一个不存在的快递，不断问快递员 | 空值缓存 |
| 缓存击穿 | 爆款商品突然卖完，大家都在抢 | 分布式锁 |
| 缓存雪崩 | 超市突然同时过期大批商品 | 随机过期时间 |

---

## 8. Redis管道Pipeline

### 8.1 概念
管道允许一次性发送多个命令，Redis批量执行，减少网络往返次数。

### 8.2 不用管道的耗时
```
命令1 -> 服务器 -> 响应1 (RTT)
命令2 -> 服务器 -> 响应2 (RTT)
命令3 -> 服务器 -> 响应3 (RTT)
总耗时 = 3 × RTT
```

### 8.3 使用管道的耗时
```
命令1, 命令2, 命令3 -> 服务器 -> 响应1, 响应2, 响应3
总耗时 = 1 × RTT
```

### 8.4 本项目代码
```java
// 位置: RedisUtil.java:36
public void executePipeline(final List<RedisOperation> ops) {
    redisTemplate.executePipelined(new SessionCallback<Object>() {
        @Override
        public Object execute(RedisOperations operations) {
            for (RedisOperation op : ops) {
                switch (op.getType()) {
                    case SET:
                        redisTemplate.opsForValue().set(op.getKey(), op.getValue());
                        break;
                    case SET_EXPIRE:
                        redisTemplate.opsForValue().set(op.getKey(), op.getValue(), op.getExpireTime(), op.getTimeUnit());
                        break;
                    // ...
                }
            }
            return null;
        }
    });
}
```

### 8.5 使用场景
- 批量读取/写入数据
- 性能敏感场景

### 8.6 通俗理解
- **不用管道**：去快递站取快递，一个一个敲门问
- **用管道**：把要问的问题列个清单，一次性递给快递员

---

## 9. Redis主从复制

### 9.1 概念
主从复制将数据从一个Redis服务器（主节点）复制到其他Redis服务器（从节点）。

### 9.2 架构
```
主节点(Master)  ->  从节点1(Slave)
      ↓                  ↓
   写操作             读操作
```

### 9.3 复制过程
1. 从节点连接主节点，发送SYNC命令
2. 主节点fork子进程执行RDB快照
3. 主节点将快照和后续命令发送给从节点
4. 从节点加载数据并执行后续命令

### 9.4 本项目配置（可扩展）
```yaml
# docker-compose.yml 可扩展配置
# 从节点配置示例
redis-slave:
    image: redis:7-alpine
    command: redis-server --slaveof master 6379
    depends_on:
        - redis
```

### 9.5 通俗理解
- 就像一个老师（主节点）教学生（从节点），老师讲什么，学生就学到什么

---

## 10. Redis哨兵与集群

### 10.1 哨兵模式（Sentinel）
- 监控主从节点状态
- 自动故障转移
- 提供服务发现

### 10.2 集群模式（Cluster）
- 数据分片（16384个槽）
- 水平扩展
- 高可用

### 10.3 本项目可扩展配置
```yaml
# docker-compose.yml 可扩展Redis集群
# Redis Sentinel配置示例
sentinel:
    image: redis:7-alpine
    command: redis-sentinel /etc/redis/sentinel.conf
```

### 10.4 通俗理解
- **哨兵**：就像保安，监控着各个服务器，坏了就通知并修复
- **集群**：就像分店，一个店忙不过来，多开几家分店

---

## 11. 项目架构图

### 11.1 整体架构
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

### 11.2 秒杀流程
```
用户请求 -> 限流检查 -> 分布式锁 -> Redis库存扣减 -> 创建订单 -> 返回结果
                         ↓
                 (防止超卖、保证原子性)
```

### 11.3 项目文件说明

| 文件 | 作用 | 涉及知识点 |
|------|------|-----------|
| `docker-compose.yml` | Redis、MySQL服务配置 | 持久化、内存淘汰 |
| `config/RedisConfig.java` | RedisTemplate配置 | 数据结构 |
| `config/RedissonConfig.java` | 分布式锁配置 | 分布式锁 |
| `lock/DistributedLock.java` | 分布式锁接口 | 分布式锁 |
| `lock/RedissonDistributedLock.java` | 分布式锁实现 | 分布式锁 |
| `service/SeckillServiceImpl.java` | 核心业务逻辑 | 缓存问题、管道 |
| `service/CachePreheatService.java` | 缓存预热 | 缓存预热 |
| `util/RedisUtil.java` | Redis工具类 | 管道、事务 |
| `test/SeckillServiceTest.java` | 单元测试 | 测试 |

### 11.4 Redis Key设计

| Key | 类型 | 说明 | 代码位置 |
|-----|------|------|---------|
| `seckill:goods:{goodsId}` | String | 秒杀商品信息 | `SeckillServiceImpl.java` |
| `seckill:stock:{goodsId}` | String | 商品库存 | `SeckillServiceImpl.java` |
| `seckill:user:{userId}:{goodsId}` | String | 用户订单标记 | `SeckillServiceImpl.java` |
| `seckill:result:{userId}:{goodsId}` | String | 秒杀结果 | `SeckillServiceImpl.java` |
| `lock:{key}` | String | 分布式锁 | `RedissonDistributedLock.java` |

---

## 附录：常见问题

### Q1: Redis和MySQL如何选？
- Redis：适合缓存、计数器、排行榜、分布式锁
- MySQL：适合持久化存储、复杂查询、事务

### Q2: 如何保证Redis数据不丢失？
- 开启AOF持久化
- 配置主从复制
- 定期备份

### Q3: Redis集群和哨兵如何选？
- 集群：数据量大的场景，支持水平扩展
- 哨兵：数据量小，但对高可用要求高的场景

---

## 技术栈

- Spring Boot 2.7.18
- Spring Data JPA
- Spring Data Redis
- Redisson (分布式锁)
- MySQL 8.0
- Redis 7.x

## 快速开始

### 1. 启动服务

```bash
# 启动Redis和MySQL
docker-compose up -d

# 启动应用
mvn spring-boot:run
```

### 2. 接口测试

```bash
# 获取秒杀商品列表
curl http://localhost:8080/seckill/list

# 执行秒杀
curl -X POST "http://localhost:8080/seckill/2001?userId=1001"

# 查询秒杀结果
curl "http://localhost:8080/seckill/result/2001?userId=1001"
```

### 3. 运行测试

```bash
mvn test
```

---

**作者**: lvdaxianer  
**项目地址**: https://gitee.com/middleware-scenario/redis.git
