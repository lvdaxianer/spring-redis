# Spring Redis 电商秒杀系统

> 这是一份让小白也能看懂Redis的实战教程，通过电商秒杀场景来讲解Redis的核心知识点。

## 目录

1. [Redis是什么？](#1-redis是什么)
   - [Redis为什么速度快？](#13-redis为什么速度快)
2. [Redis数据结构](#2-redis数据结构)
3. [Redis不同数据类型的底层实现](#3-redis不同数据类型的底层实现)
4. [Redis持久化](#4-redis持久化)
5. [Redis过期策略与内存淘汰](#5-redis过期策略与内存淘汰)
6. [Redis事务](#6-redis事务)
7. [Redis分布式锁](#7-redis分布式锁)
8. [Redis缓存问题](#8-redis缓存问题)
9. [Redis管道Pipeline](#9-redis管道pipeline)
10. [Redis主从复制](#10-redis主从复制)
11. [Redis哨兵与集群](#11-redis哨兵与集群)
12. [Redis在秒杀场景的高级应用](#12-redis在秒杀场景的高级应用)
13. [项目架构图](#13-项目架构图)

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

### 1.3 Redis为什么速度快？

Redis之所以快，主要有以下几个原因：

#### 1.3.1 纯内存操作

```
传统数据库：  请求 -> 磁盘 -> 寻址 -> 读取 -> 返回   (毫秒级)
Redis：       请求 -> 内存 -> 读取 -> 返回           (纳秒级)

磁盘访问时间：  毫秒级（ms）= 10万纳秒
内存访问时间：  纳秒级（ns）
差距：10万倍！
```

#### 1.3.2 单线程模型

```python
# 多线程问题
线程1 -> 获取锁 -> 操作 -> 释放锁
线程2 -> 等待锁 -> 获取锁 -> 操作 -> 释放锁
线程3 -> 等待锁 -> 等待锁 -> ...

# Redis单线程
请求1 -> 处理 -> 返回
请求2 -> 处理 -> 返回  
请求3 -> 处理 -> 返回
（无需等待，平等处理）
```

**优点**：
- 避免上下文切换
- 避免锁竞争
- 代码简单清晰

#### 1.3.3 I/O多路复用

```python
# 传统方式：一个请求一个线程
线程1 处理 请求1
线程2 处理 请求2
线程3 处理 请求3
（资源消耗大）

# Redis：单线程处理所有请求
epoll/select 监听所有socket
有事件 -> 读取 -> 处理 -> 返回
（一个线程搞定所有请求）
```

#### 1.3.4 高效数据结构

Redis的底层数据结构经过了高度优化，如：
- 跳表（skiplist）：O(logN)查找
- 压缩列表（ziplist）：内存紧凑
- 简单动态字符串（SDS）：O(1)获取长度

### 1.4 应用场景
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

## 3. Redis不同数据类型的底层实现

> 为什么Redis的String、List、Hash等操作都这么快？因为底层用了不同的高效数据结构！

### 3.1 数据类型与底层实现对应表

```
┌─────────────────────────────────────────────────────────────┐
│                      Redis 数据类型                          │
├─────────────────────────────────────────────────────────────┤
│                                                             │
│  String        List        Hash        Set        ZSet      │
│    │            │           │           │           │       │
│    ▼            ▼           ▼           ▼           ▼       │
│ ┌──────┐   ┌────────┐  ┌────────┐  ┌────────┐  ┌────────┐   │
│ │ SDS  │   │quicklist│  │ ziplist│  │ intset │  │ skiplist│  │
│ │ 整数 │   │(双向链表+│  │(压缩列)│  │(整数集)│  │ (跳表) │  │
│ │      │   │压缩列表)│  │hashtable│ │hashtable│ │hashtable│  │
│ └──────┘   └────────┘  └────────┘  └────────┘  └────────┘   │
│                                                             │
└─────────────────────────────────────────────────────────────┘
```

### 3.2 String（字符串）的底层实现

#### 3.2.1 两种实现方式

| 底层实现 | 说明 | 存储场景 |
|---------|------|---------|
| **SDS (Simple Dynamic String)** | 动态字符串，O(1)获取长度 | 普通字符串 |
| **整数** | 直接存储整数值 | 数字、计数器 |

#### 3.2.2 SDS结构（C语言源码简化）

```c
struct sdshdr {
    int len;    // 字符串长度（4字节）
    int free;   // 剩余空间（4字节）
    char buf[]; // 实际数据（柔性数组）
};
```

**优点**：
- O(1)获取长度（不需要遍历）
- 防止缓冲区溢出
- 减少内存重分配次数

#### 3.2.3 通俗理解

```
SDS就像一个智能盒子：
┌─────────────────┐
│  len=5, free=3 │
│  ┌───────────┐  │
│  │  H e l l o│  │
│  └───────────┘  │
└─────────────────┘
- 知道装了多少东西（len）
- 知道还有多少空间（free）
- 不需要每次添加时都重新找盒子
```

### 3.3 List（列表）的底层实现

#### 3.3.1 quicklist（快速列表）

quicklist是双向链表 + 压缩列表的组合，兼顾了内存效率和查询效率。

```
┌─────────────────────────────────────┐
│           quicklist                  │
├─────────────────────────────────────┤
│  head ──► [zip1] ──► [zip2] ──► tail │
│  ◄────────── 双向链表 ◄──────────    │
└─────────────────────────────────────┘

每个zip是一个压缩列表，可以存储多个元素
```

**通俗理解**：就像一列火车，每节车厢（压缩列表）可以装多个货物（元素），车厢之间用链子连起来。

### 3.4 Hash（哈希）的底层实现

#### 3.4.1 两种实现方式

| 底层实现 | 元素数量 | 特点 |
|---------|---------|------|
| **ziplist** | < 512个 | 内存紧凑，查询稍慢 |
| **hashtable** | >= 512个 | 查询快，内存稍多 |

#### 3.4.2 ziplist结构

```
ziplist:                   hashtable:
┌────┬────┬────┬────┐     ┌────┬────┬────┬────┐
│k1  │v1  │k2  │v2  │     │key │val │key │val │
└────┴────┴────┴────┘     └────┴────┴────┴────┘
(连续内存，紧凑)            (哈希表，O(1)查找)
```

**通俗理解**：
- **ziplist** = 整理箱（东西少时，一个箱子全装下，找东西需要从头遍历）
- **hashtable** = 文件柜（东西多时，按类别分抽屉，快速找到）

### 3.5 Set（集合）的底层实现

#### 3.5.1 两种实现方式

| 底层实现 | 元素类型 | 特点 |
|---------|---------|------|
| **intset** | 纯整数 | 内存极小，O(n)查询 |
| **hashtable** | 任意类型 | O(1)查询 |

#### 3.5.2 intset结构

```
intset:                    hashtable:
┌────┬────┬────┬────┐     ┌────┬────┐
│ 1  │ 3  │ 5  │ 7  │     │key │NULL│
└────┴────┴────┴────┘     └────┴────┘
(整数数组，自动排序)        (用NULL表示集合成员)
```

**通俗理解**：
- **intset** = 成绩单（只有数字，按顺序排好，查找需要遍历）
- **hashtable** = 点名册（各种名字，快速找到）

### 3.6 ZSet（有序集合）的底层实现

#### 3.6.1 两种实现方式

| 底层实现 | 元素数量 | 特点 |
|---------|---------|------|
| **ziplist** | < 128个 | 内存紧凑 |
| **skiplist + hashtable** | >= 128个 | O(logN)查找和排序 |

#### 3.6.2 跳表（skiplist）结构

```
┌─────────────────────────────────────────────────┐
│              skiplist (跳表)                     │
├─────────────────────────────────────────────────┤
│  Level 3:  ──────────────────► [5] ──────────► │
│  Level 2:  ─────► [3] ──────► [5] ────────►   │
│  Level 1:  ──► [1] ──► [2] ──► [3] ──► [4] ─►│
└─────────────────────────────────────────────────┘

查找过程：从最高层开始，一层一层往下跳
例如找4：Level3 -> 5(太大) -> Level2 -> 3 -> Level1 -> 4
```

**通俗理解**：就像查字典的目录，先翻到大概位置（高层），再一层一层细化（低层）。

### 3.7 数据类型选择策略

Redis会根据数据量自动选择底层实现：

| 数据量 | String | List | Hash | Set | ZSet |
|--------|--------|------|------|-----|------|
| 少量数据 | SDS | ziplist | ziplist | intset | ziplist |
| 大量数据 | SDS | quicklist | hashtable | hashtable | skiplist |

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

## 5. Redis过期策略与内存淘汰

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

## 6. Redis事务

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

## 7. Redis分布式锁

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

## 8. Redis缓存问题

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

## 9. Redis管道Pipeline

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

## 10. Redis主从复制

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

## 11. Redis哨兵与集群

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

## 12. Redis在秒杀场景的高级应用

> Redis在秒杀等高并发场景下不仅仅用作缓存，还有很多强大的功能。本章节详细介绍Redis在秒杀场景中的10大应用。

### 11.1 限流

#### 11.1.1 什么是限流？
限流是指限制请求频率，防止系统被海量请求压垮。在秒杀场景中，限流可以保护后端系统不被瞬间的高并发请求击垮。

#### 11.1.2 限流算法

| 算法 | 原理 | 优点 | 缺点 | 本项目实现 |
|------|------|------|------|----------|
| 固定窗口 | 每个时间窗口限制固定数量 | 简单 | 边界有突刺 | 否 |
| 滑动窗口 | 滑动的时间窗口 | 精确 | 实现复杂 | 否 |
| 令牌桶 | 固定速率添加令牌 | 允许突发流量 | 实现复杂 | **是** |
| 漏桶 | 固定速率消费请求 | 流量平滑 | 不允许突发 | 否 |

#### 11.1.3 通俗理解
- **令牌桶**：就像景区入口的检票口，固定时间放一批人进去，进去后可以随便逛
- **漏桶**：就像自来水龙头，滴水的速度是固定的，不管有多少水龙头进来

#### 11.1.4 代码实现
```java
// 位置: service/RateLimitService.java:38
public boolean tryAcquire(String key, int maxRequests, int timeWindow) {
    // 使用Lua脚本保证原子性
    String script = 
        "local current = redis.call('incr', KEYS[1]) " +
        "if current == 1 then " +
        "    redis.call('expire', KEYS[1], ARGV[1]) " +
        "end " +
        "if current > tonumber(ARGV[2]) then " +
        "    return 0 " +
        "end " +
        "return 1";
    
    // 执行限流逻辑...
}
```

#### 11.1.5 代码位置
| 功能 | 文件位置 | 行号 |
|------|---------|------|
| 令牌桶限流 | `RateLimitService.java` | 38-58 |
| 滑动窗口限流 | `RateLimitService.java` | 66-100 |
| 基于IP限流 | `RateLimitService.java` | 108-116 |
| 基于用户限流 | `RateLimitService.java` | 124-132 |

---

### 11.2 计数器

#### 11.2.1 什么是计数器？
计数器用于统计各种数据，如页面访问量（PV）、独立访客数（UV）、抢购次数、成功率等。

#### 11.2.2 Redis计数器实现原理
- **String类型**：使用INCR命令原子递增，适合简单计数
- **Set类型**：使用集合存储用户ID，自动去重，适合UV统计
- **HyperLogLog**：使用概率算法，适合海量数据统计，占用内存极小

#### 11.2.3 通俗理解
- **PV**：就像博物馆的入场人数计数器，每进去一个人就+1
- **UV**：就像博物馆的visitor卡，每人一张卡，卡片不重复
- **HyperLogLog**：就像用一杯水估算游泳池的人数，虽然有误差但很快

#### 11.2.4 代码实现
```java
// 位置: service/CounterService.java:43
// 记录页面PV
public long incrementPv(String pageId) {
    String key = PV_KEY + pageId + ":" + getTodayKey();
    Long count = redisTemplate.opsForValue().increment(key);
    redisTemplate.expire(key, 7, TimeUnit.DAYS); // 保留7天
    return count != null ? count : 0;
}

// 位置: service/CounterService.java:62
// 记录UV（独立访客）- 使用Set自动去重
public long addUv(Long userId, String pageId) {
    String key = UV_KEY + pageId + ":" + getTodayKey();
    Long count = redisTemplate.opsForSet().add(key, userId.toString());
    return count != null ? count : 0;
}

// 位置: service/CounterService.java:119
// 使用HyperLogLog统计在线人数
public long getOnlineCount(String activityId) {
    String key = "online:" + activityId;
    Long count = redisTemplate.opsForHyperLogLog().size(key);
    return count != null ? count : 0;
}
```

#### 11.2.5 代码位置
| 功能 | 文件位置 | 行号 |
|------|---------|------|
| PV统计 | `CounterService.java` | 43-52 |
| UV统计 | `CounterService.java` | 62-73 |
| 订单数统计 | `CounterService.java` | 82-91 |
| 成功率统计 | `CounterService.java` | 100-118 |
| HyperLogLog在线统计 | `CounterService.java` | 127-136 |

---

### 11.3 消息队列

#### 11.3.1 什么是消息队列？
消息队列是一种异步通信机制，用于将请求暂时存储，然后由后台系统慢慢处理。在秒杀场景中，可以将瞬时的大量请求排队处理，起到削峰填谷的作用。

#### 11.3.2 Redis消息队列实现

| 实现方式 | 原理 | 优点 | 缺点 | 适用场景 |
|---------|------|------|------|---------|
| List | LPUSH + RPOP | 简单可靠 | 无广播 | 单消费者 |
| Pub/Sub | 发布订阅 | 实时性好 | 无持久化 | 实时通知 |
| Stream | 新版消息队列 | 功能完善 | 复杂度高 | 企业级应用 |

#### 11.3.3 通俗理解
- **List队列**：就像餐厅的取号机，先取号排队，叫号取餐
- **Pub/Sub**：就像广播，有人说话所有人都能听到
- **Stream**：就像快递公司的物流系统，可以追踪每个包裹

#### 11.3.4 代码实现
```java
// 位置: service/MessageQueueService.java:38
// 发送秒杀消息到队列
public boolean sendSeckillMessage(Long userId, Long goodsId) {
    String queueKey = QUEUE_KEY + goodsId;
    String message = userId + ":" + goodsId + ":" + System.currentTimeMillis();
    
    // 使用List实现消息队列
    Long size = redisTemplate.opsForList().rightPush(queueKey, message);
    return true;
}

// 位置: service/MessageQueueService.java:139
// 延迟消息队列（使用Sorted Set实现）
public void sendDelayMessage(String message, long delayMs) {
    String delayKey = "mq:delay:seckill";
    long executeTime = System.currentTimeMillis() + delayMs;
    
    // 使用Sorted Set，score为执行时间戳
    redisTemplate.opsForZSet().add(delayKey, message, executeTime);
}
```

#### 11.3.5 代码位置
| 功能 | 文件位置 | 行号 |
|------|---------|------|
| 消息入队 | `MessageQueueService.java` | 38-56 |
| 消息消费 | `MessageQueueService.java` | 65-88 |
| 死信队列 | `MessageQueueService.java` | 97-118 |
| 延迟消息 | `MessageQueueService.java` | 139-154 |

---

### 11.4 排行榜

#### 11.4.1 什么是排行榜？
排行榜用于展示销售排名、抢购速度排名等。Redis的ZSet（有序集合）是实现排行榜的最佳选择。

#### 11.4.2 ZSet实现原理
- 每个元素关联一个分数（score）
- 元素按分数排序
- 支持快速插入、删除、查找

#### 11.4.3 通俗理解
- 就像奥运会的奖牌榜，谁的分高谁排前面，而且更新很快

#### 11.4.4 代码实现
```java
// 位置: service/RankingService.java:31
// 更新商品销量排行
public void incrementGoodsSales(Long goodsId, double increment) {
    String rankingKey = GOODS_RANKING_KEY + "sales";
    // ZSet自动按分数排序
    redisTemplate.opsForZSet().incrementScore(rankingKey, goodsId.toString(), increment);
}

// 位置: service/RankingService.java:50
// 获取排行榜前N名
public Set<Object> getSeckillTopList(int limit) {
    String rankingKey = GOODS_RANKING_KEY + "sales";
    // 倒序获取
    return redisTemplate.opsForZSet().reverseRange(rankingKey, 0, limit - 1);
}
```

#### 11.4.5 代码位置
| 功能 | 文件位置 | 行号 |
|------|---------|------|
| 更新销量 | `RankingService.java` | 31-37 |
| 获取排行 | `RankingService.java` | 50-65 |
| 获取排名 | `RankingService.java` | 74-79 |
| 记录购买时间 | `RankingService.java` | 88-101 |

---

### 11.5 验证码

#### 11.5.1 什么是验证码？
验证码用于防止恶意刷接口、保护系统安全。常见的验证码有短信验证码和图形验证码。

#### 11.5.2 Redis存储验证码原理
- 生成随机验证码
- 存储到Redis，设置过期时间
- 验证时比对，验证成功后删除

#### 11.5.3 通俗理解
- 就像酒店的门卡，有时间限制，过期了就不能开门

#### 11.5.4 代码实现
```java
// 位置: service/CaptchaService.java:38
// 生成短信验证码
public String generateSmsCaptcha(String phone, String ip) {
    // 检查获取次数（防刷）
    if (!checkCaptchaCount(ip)) {
        return null;
    }
    
    // 生成6位数字验证码
    String captcha = generateCaptcha(CAPTCHA_LENGTH);
    
    // 存储到Redis，5分钟过期
    String key = CAPTCHA_KEY + "sms:" + phone;
    redisTemplate.opsForValue().set(key, captcha, CAPTCHA_EXPIRE, TimeUnit.SECONDS);
    
    return captcha;
}
```

#### 11.5.5 代码位置
| 功能 | 文件位置 | 行号 |
|------|---------|------|
| 短信验证码生成 | `CaptchaService.java` | 38-63 |
| 短信验证码验证 | `CaptchaService.java` | 72-89 |
| 图形验证码生成 | `CaptchaService.java` | 98-118 |
| 图形验证码验证 | `CaptchaService.java` | 127-145 |

---

### 11.6 分布式ID生成

#### 11.6.1 什么是分布式ID？
在分布式系统中，每个订单都需要一个唯一的ID。Redis的INCR命令可以生成唯一的递增ID。

#### 11.6.2 ID生成算法

| 算法 | 原理 | 优点 | 缺点 | 本项目实现 |
|------|------|------|------|----------|
| Redis INCR | 原子递增 | 简单高效 | 单点问题 | **是** |
| 雪花算法 | 时间戳+机器ID+序列号 | 高性能 | 需要配置 | **是** |
| UUID | 随机字符串 | 本地生成 | 无序且长 | 是 |

#### 11.6.3 通俗理解
- **INCR**：就像银行叫号机，每来一个客户，号码+1，保证唯一
- **雪花算法**：就像身份证号，出生地+出生日期+顺序，含义丰富

#### 11.6.4 代码实现
```java
// 位置: service/OrderIdGeneratorService.java:33
// 生成唯一订单号
public String generateOrderId() {
    long timestamp = System.currentTimeMillis();
    
    // Redis原子递增
    String dateKey = ORDER_ID_KEY + getTodayKey();
    Long sequence = redisTemplate.opsForValue().increment(dateKey);
    
    // 拼接：时间戳 + 业务标识 + 序列号 + 随机数
    String orderId = String.format("%d1000%09d%02d", timestamp, sequence, random);
    
    return orderId;
}

// 位置: service/OrderIdGeneratorService.java:161
// 雪花算法实现
public long generateIdBySnowflake(int dataCenterId, int machineId) {
    SnowflakeIdGenerator generator = new SnowflakeIdGenerator(dataCenterId, machineId);
    return generator.nextId();
}
```

#### 11.6.5 代码位置
| 功能 | 文件位置 | 行号 |
|------|---------|------|
| 基础订单号生成 | `OrderIdGeneratorService.java` | 33-60 |
| Lua脚本生成 | `OrderIdGeneratorService.java` | 69-95 |
| 批量生成 | `OrderIdGeneratorService.java` | 104-113 |
| 雪花算法 | `OrderIdGeneratorService.java` | 123-161 |

---

### 11.7 秒杀场景Redis功能汇总

| 功能 | 作用 | 使用的数据结构 | 代码文件 |
|------|------|---------------|---------|
| 限流 | 防止系统被高并发击垮 | String (INCR) | `RateLimitService.java` |
| 计数器 | 统计PV、UV、销量等 | String/Set/HyperLogLog | `CounterService.java` |
| 消息队列 | 异步处理、削峰填谷 | List/Stream | `MessageQueueService.java` |
| 排行榜 | 销售排名、抢购速度 | ZSet | `RankingService.java` |
| 验证码 | 防刷接口、保护系统 | String | `CaptchaService.java` |
| ID生成 | 订单号、唯一标识 | String (INCR) | `OrderIdGeneratorService.java` |
| 缓存 | 商品信息、库存 | String | `SeckillServiceImpl.java` |
| 分布式锁 | 保证原子性操作 | String | `RedissonDistributedLock.java` |

---

## 13. 项目架构图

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
| `service/RateLimitService.java` | 限流服务 | **限流算法** |
| `service/CounterService.java` | 计数器服务 | **PV/UV/HyperLogLog** |
| `service/MessageQueueService.java` | 消息队列服务 | **削峰填谷** |
| `service/RankingService.java` | 排行榜服务 | **ZSet有序集合** |
| `service/CaptchaService.java` | 验证码服务 | **防刷** |
| `service/OrderIdGeneratorService.java` | 订单号生成 | **分布式ID** |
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
