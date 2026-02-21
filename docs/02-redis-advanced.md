# Redis高级应用

> 本文档介绍Redis在缓存问题、管道、主从复制和集群方面的高级应用。

---

## 目录

8. [Redis缓存问题](#8-redis缓存问题)
9. [Redis管道Pipeline](#9-redis管道pipeline)
10. [Redis主从复制](#10-redis主从复制)
11. [Redis哨兵与集群](#11-redis哨兵与集群)

---

## 8. Redis缓存问题

### 8.1 缓存穿透

#### 8.1.1 问题描述

**缓存穿透**：查询一个**不存在**的数据，每次都要查数据库。

```
正常情况：
  用户请求 -> Redis（有） -> 直接返回
  
缓存穿透：
  用户请求 -> Redis（没有） -> 数据库（也没有） -> 返回空
       │
       └─> 1000个用户同时查一个不存在的快递
              ↓
           数据库压力巨大 -> 崩溃！
```

#### 8.1.2 解决方案：空值缓存

```java
// 位置: SeckillServiceImpl.java
public SeckillGoods getSeckillGoods(Long goodsId) {
    String goodsKey = "seckill:goods:" + goodsId;
    
    // 1. 先查Redis
    Object cachedGoods = redisTemplate.opsForValue().get(goodsKey);
    
    if (cachedGoods != null) {
        return (SeckillGoods) cachedGoods;
    }
    
    // 2. Redis没有，查数据库
    SeckillGoods goods = seckillGoodsRepository.findByGoodsId(goodsId);
    
    // 3. 数据库也没有！
    if (goods == null) {
        // 👇 关键：写入空值缓存！
        redisTemplate.opsForValue().set(goodsKey, "NULL", 5, TimeUnit.MINUTES);
        return null;
    }
    
    // 4. 数据库有，存入Redis
    redisTemplate.opsForValue().set(goodsKey, goods, 1, TimeUnit.HOURS);
    return goods;
}
```

**通俗理解：**
> 就像快递站：
> - 有人问"我的快递在不在？"
> - 快递站查了一下：没有！
> - 但快递站记住这个人问过了（写入"没有"的标记）
> - 下次再来问，直接说"没有"，不用再查
> - 这个"没有"的记录5分钟后过期

#### 8.1.3 补充方案：布隆过滤器

布隆过滤器是一种"快速判断数据是否存在"的数据结构。

### 8.2 缓存击穿

#### 8.2.1 问题描述

**缓存击穿**：某个**热点key过期**瞬间，大量请求涌入数据库。

```
热点商品（比如iPhone秒杀）：
  Redis: seckill:goods:8888 = 商品信息（设置了1小时过期）
  
  1小时后过期了...
  
  同时10000个请求进来 ->
    Redis（没有） ->
      10000个请求同时查数据库 ->
        数据库崩溃！
```

#### 8.2.2 解决方案：分布式锁

```java
// 位置: SeckillServiceImpl.java
public SeckillGoods getSeckillGoods(Long goodsId) {
    String goodsKey = "seckill:goods:" + goodsId;
    
    // 1. 先从缓存拿
    Object cachedGoods = redisTemplate.opsForValue().get(goodsKey);
    if (cachedGoods != null) {
        return (SeckillGoods) cachedGoods;
    }
    
    // 2. 缓存没有，尝试获取分布式锁
    String lockKey = "seckill:goods:lock:" + goodsId;
    boolean lockAcquired = distributedLock.tryLock(lockKey, 5000, 500);
    
    if (!lockAcquired) {
        // 没拿到锁，等一下再试（可能别人正在查）
        try {
            Thread.sleep(100);
        } catch (InterruptedException e) {}
        
        // 再次尝试从缓存获取（可能已经有人放进来了）
        cachedGoods = redisTemplate.opsForValue().get(goodsKey);
        if (cachedGoods != null) {
            return (SeckillGoods) cachedGoods;
        }
        return null;
    }
    
    try {
        // 3. 拿到锁了，查数据库（只查一次！）
        SeckillGoods goods = seckillGoodsRepository.findByGoodsId(goodsId);
        
        // 4. 存入Redis
        if (goods != null) {
            redisTemplate.opsForValue().set(goodsKey, goods, 1, TimeUnit.HOURS);
        }
        
        return goods;
        
    } finally {
        // 5. 释放锁
        distributedLock.unlock(lockKey);
    }
}
```

**通俗理解：**
> 就像热门电影开场：
> - 电影票开售（相当于热点key过期）
> - 大家都来抢（大量请求）
> - 派一个人在门口维持秩序（分布式锁）
> - 第一个进去买票，出来告诉所有人"票买到了"（缓存已更新）
> - 其他人不必再进去了

### 8.3 缓存雪崩

#### 8.3.1 问题描述

**缓存雪崩**：大量缓存**同时过期**，导致数据库压力激增。

```
双11零点：
  10万个商品的缓存 同时设置1小时过期
  
  1小时后...
  
  10万个请求同时进来 ->
    Redis（都没有） ->
      10万个请求同时查数据库 ->
        数据库崩溃！！！
```

#### 8.3.2 解决方案：随机过期时间

```java
// 位置: SeckillServiceImpl.java
// 基础过期时间1小时 + 随机0-5分钟
long expireTime = SECKILL_EXPIRE_TIME + (long) (Math.random() * 300);

redisTemplate.opsForValue().set(
    goodsKey, 
    goods, 
    expireTime,  // 不是固定的1小时，而是随机的！
    TimeUnit.SECONDS
);
```

**通俗理解：**
> 就像让一批人错峰吃饭：
> - 不要让大家12点同时去食堂
> - 有人11:45去，有人12:00去，有人12:15去
> - 食堂就不会太拥挤

### 8.4 三大缓存问题对比

| 问题 | 原因 | 解决方案 | 比喻 |
|------|------|---------|------|
| **缓存穿透** | 查询不存在的数据 | 空值缓存 | 查一个不存在的快递 |
| **缓存击穿** | 热点key过期瞬间 | 分布式锁 | 爆款商品突然卖完 |
| **缓存雪崩** | 大量key同时过期 | 随机过期时间 | 超市同时过期大批商品 |

---

## 9. Redis管道Pipeline

### 9.1 概念 - 为什么要用管道？

正常情况下，每个Redis命令都需要"往返"一次：

```
不用管道（串行）：
  发送命令1 -> 等服务器处理 -> 收到回复  （1次网络往返）
  发送命令2 -> 等服务器处理 -> 收到回复  （1次网络往返）
  发送命令3 -> 等服务器处理 -> 收到回复  （1次网络往返）
  
  总耗时 = 3 × 网络延迟
```

用管道（批量）：

```
用管道（并行）：
  一次性发送：命令1、命令2、命令3
  一次性收到：回复1、回复2、回复3
  
  总耗时 = 1 × 网络延迟
```

### 9.2 对比图

```
传统方式（一个一个来）：
  客户端 ──► 命令1 ──► 服务器 ──► 响应1 ──► 客户端
                                      │
  客户端 ──► 命令2 ──► 服务器 ──► 响应2 ──► 客户端
                                      │
  客户端 ──► 命令3 ──► 服务器 ──► 响应3 ──► 客户端
                                       
  总耗时：T1 + T2 + T3

管道方式（一起发送）：
  客户端 ──► 命令1+命令2+命令3 ──► 服务器 ──► 响应1+响应2+响应3 ──► 客户端
                                       
  总耗时：T1
```

### 9.3 本项目代码

```java
// 位置: RedisUtil.java
public void executePipeline(final List<RedisOperation> ops) {
    redisTemplate.executePipelined(new SessionCallback<Object>() {
        @Override
        public Object execute(RedisOperations operations) {
            for (RedisOperation op : ops) {
                switch (op.getType()) {
                    case SET:
                        // 执行set操作
                        redisTemplate.opsForValue().set(op.getKey(), op.getValue());
                        break;
                    case SET_EXPIRE:
                        // 执行set带过期时间
                        redisTemplate.opsForValue().set(
                            op.getKey(), 
                            op.getValue(), 
                            op.getExpireTime(), 
                            op.getTimeUnit()
                        );
                        break;
                    case DELETE:
                        // 执行删除
                        redisTemplate.delete(op.getKey());
                        break;
                    // ... 其他操作
                }
            }
            return null;  // 这里返回null是正常的
        }
    });
}
```

### 9.4 使用场景

- **批量读取**：一次读取100个商品信息
- **批量写入**：一次写入100个订单
- **性能敏感**：高并发场景

### 9.5 通俗理解

```
去快递站取快递：

不用管道（逐个问）：
  你：我的快递呢？  店员：查一下... 在这边
  你：那个呢？      店员：查一下... 也在
  你：还有那个？    店员：查一下... 找到了
  
  每次都要问，等回复，再问下一个
  
用管道（列清单）：
  你：帮我查一下这几个快递（递上清单）
  店员：（一次查完）都在这边，都找到了
  
  一次提交，全部搞定！
```

---

## 10. Redis主从复制

### 10.1 概念

**主从复制**就是"一个老师（主节点）教多个学生（从节点）"：

```
主节点（Master）：
  - 负责处理写操作（增、删、改）
  - 数据变化时，通知从节点
  
从节点（Slave）：
  - 负责处理读操作（查）
  - 自动同步主节点的数据
```

### 10.2 架构图

```
                    读操作
        ┌───────────┴───────────┐
        │                       │
        ▼                       ▼
   从节点1                 从节点2
        │                       │
        └───────────┬───────────┘
                    │
                    ▼
              主节点（写操作）
                    │
                    ▼
               数据库
```

### 10.3 复制过程

```
1. 从节点连接主节点，发送 SYNC 命令
2. 主节点 fork 子进程，执行 RDB 快照（后台保存数据）
3. 主节点将快照发送给从节点
4. 从节点加载数据
5. 之后主节点每次写操作，都发给从节点执行
```

### 10.4 通俗理解

```
就像老师教学生：
  老师（主节点）教 知识A、知识B、知识C
        │
        ├──► 学生1（全抄）───► 课后复习
        ├──► 学生2（全抄）───► 课后复习
        └──► 学生3（全抄）───► 课后复习

  老师以后教新知识（写操作）：
        ├──► 学生1───► 记住
        ├──► 学生2───► 记住
        └──► 学生3───► 记住
        
  结果：大家学的内容都一样！
```

### 10.5 本项目可扩展配置

```yaml
# docker-compose.yml 可扩展配置
# 从节点配置示例
redis-slave:
    image: redis:7-alpine
    command: redis-server --slaveof master 6379
    depends_on:
        - redis
```

---

## 11. Redis哨兵与集群

### 11.1 哨兵模式（Sentinel）

**哨兵** = 监控 + 自动故障转移 + 服务发现

```
没有哨兵（危险）：
  主节点  ──► 从节点
      │
      ✗ 坏了！
      │
      从节点无法自动升级为主节点
      
有哨兵（安全）：
        ┌─────────┐
        │  哨兵   │  <- 24小时监控
        └────┬────┘
             │
       ┌─────┼─────┐
       │           │
       ▼           ▼
    主节点      从节点
       │           │
       ✗ 坏了！    │
       │           │
       ▼           ▼
    哨兵检测到   哨兵自动把
    主节点下线   从节点升级为主节点
```

### 11.2 集群模式（Cluster）

**集群** = 数据分片 + 高可用

```
集群（3个主节点）：
  
  主节点1         主节点2         主节点3
  (0-5460)       (5461-10922)   (10923-16383)
     │               │               │
     └───────────────┼───────────────┘
                     │
               自动路由
               
  总共16384个槽（slot），自动分配到各个节点
```

### 11.3 通俗理解

**哨兵** = 保安
> 保安24小时巡逻，发现问题自动报警并处理

**集群** = 分店
> 一家店忙不过来，多开几家分店，每家负责不同区域

### 11.4 本项目可扩展配置

```yaml
# docker-compose.yml 可扩展Redis集群
# Redis Sentinel配置示例
sentinel:
    image: redis:7-alpine
    command: redis-sentinel /etc/redis/sentinel.conf
```

---

[返回目录](./README.md)
