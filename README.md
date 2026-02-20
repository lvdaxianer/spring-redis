# Spring Redis 电商秒杀系统

> 这是一份让小白也能看懂Redis的实战教程，通过电商秒杀场景来讲解Redis的核心知识点。即使你之前完全没接触过Redis，也能通过这个教程和项目学会Redis的核心用法。

## 目录

1. [Redis是什么？](#1-redis是什么)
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

### 1.1 概念 - 简单理解

**Redis**（Remote Dictionary Server，远程字典服务器）是一个开源的**内存数据库**。

你可以把Redis理解成一个超级快的"记事本"：
- 它把数据存在**内存**里（就像你把常用东西放在书桌上，找起来特别快）
- 它可以存储各种格式的数据（文字、数字、列表、集合等）
- 它支持多种编程语言（Java、Python、Node.js等）连接使用

**为什么叫"字典"？**
> 就像新华字典可以根据"字"查到"解释"，Redis可以根据"键"（key）查到"值"（value）。例如：根据"商品库存"这个键，能查到"100"这个值。

### 1.2 为什么使用Redis？

| 特点 | 说明 | 举例 |
|------|------|------|
| **速度快** | 数据存在内存中，读取速度可达10万次/秒 | 查数据库需要10毫秒，查Redis只需要0.01毫秒 |
| **支持多种数据结构** | String、Hash、List、Set、ZSet | 可以存字符串、列表、排行榜等各种数据 |
| **支持事务** | 可以原子性地执行多个命令 | 转账时扣款和加款必须一起成功 |
| **支持主从复制** | 实现数据备份和高可用 | 主服务器坏了，从服务器可以接着用 |
| **支持集群** | 支持水平扩展，数据分片存储 | 一台Redis不够用，可以加10台 |

### 1.3 Redis为什么这么快？

想象一下你要找一本书：

#### 1.3.1 纯内存操作 - 就像把书放在书桌上

```
传统数据库（MySQL）：
  请求 -> 硬盘（去书架找书）-> 读取 -> 返回
  耗时：大约 10毫秒（ms）
  
Redis：
  请求 -> 内存（书桌就在手边）-> 读取 -> 返回  
  耗时：大约 0.01毫秒（μs）
  
差距：1000倍！！！
```

**通俗理解：**
> 想象你要查一个单词的意思：
> - 去书架找词典（传统数据库）：需要走过去、翻找，可能要5分钟
> - 直接问老师（Redis）：老师就在旁边，1秒钟就告诉你

#### 1.3.2 单线程模型 - 就像一个老师服务全班

**多线程的困扰（其他数据库）：**
```
线程1（同学A） -> 想要使用CPU资源
线程2（同学B） -> 等待线程1用完
线程3（同学C） -> 等待线程2用完
...
结果：大家都要排队，浪费时间
```

**Redis单线程：**
```
请求1（问题1） -> 老师回答 -> 返回
请求2（问题2） -> 老师回答 -> 返回  
请求3（问题3） -> 老师回答 -> 返回
请求4（问题4） -> 老师回答 -> 返回
...
大家都有机会问老师，不用排队！
```

**为什么单线程反而更快？**
1. **不用排队**：没有锁竞争，大家都是平等的
2. **不用切换**：一个老师从头服务到尾，不用来回换人
3. **代码简单**：处理逻辑更清晰，不容易出错

#### 1.3.3 I/O多路复用 - 就像一个前台接待

**传统方式（一个请求一个线程）：**
```
前台1 -> 接待 客户1
前台2 -> 接待 客户2  
前台3 -> 接待 客户3
...
需要很多前台，很浪费资源
```

**Redis方式（I/O多路复用）：**
```
一个前台（epoll/select）
  监听所有客户来访
  
客户1来了 -> 接待 -> 办理 -> 送走
客户2来了 -> 接待 -> 办理 -> 送走
客户3来了 -> 接待 -> 办理 -> 送走
...
一个前台搞定所有客户！
```

#### 1.3.4 高效数据结构

Redis底层使用了各种"黑科技"数据结构，让操作特别快：
- **跳表（skiplist）**：查字典时，先翻到大概位置，再一层层找，特别快
- **压缩列表（ziplist）**：像真空包装一样，把东西紧紧叠在一起，节省空间
- **简单动态字符串（SDS）**：盒子外面写着"里面有多少东西"，不用打开数

### 1.4 应用场景

| 场景 | 说明 | 本项目中的应用 |
|------|------|--------------|
| **缓存热点数据** | 把常用的数据放Redis里，加快访问速度 | 秒杀商品信息、库存 |
| **分布式锁** | 保证同一时间只有一个服务能操作 | 防止超卖、库存扣减 |
| **消息队列** | 异步处理请求，削峰填谷 | 订单处理 |
| **计数器** | 统计访问量、点赞数 | 页面访问量PV |
| **排行榜** | 按分数排序 | 销售排行榜 |
| **限流** | 限制请求频率 | 防止恶意刷接口 |

### 1.5 本项目位置

```bash
docker-compose.yml  # Redis服务配置
```

---

## 2. Redis数据结构

### 2.1 概念 - 为什么需要多种数据结构？

Redis就像一个多功能"工具箱"，里面有5种不同的工具（数据结构），每种工具适合做不同的事情。

想象你要整理房间：
- **String（字符串）**：就像一个盒子，可以放任何东西
- **Hash（哈希）**：就像一个柜子，有很多带标签的抽屉
- **List（列表）**：就像一串珠子，有头有尾
- **Set（集合）**：就像一个麻袋，东西放进去就Unique（唯一）了
- **ZSet（有序集合）**：就像一个排行榜，按分数排好序

### 2.2 5种数据结构详解

| 数据类型 | 存储形式 | 特点 | 适用场景 | 本项目使用位置 |
|---------|---------|------|---------|--------------|
| **String** | 一个值 | 最简单，可以是文字、数字、JSON | 缓存、计数器、分布式锁 | `SeckillServiceImpl.java` |
| **Hash** | 键值对集合 | 适合存对象，像Java的Map | 存储用户信息、购物车 | 本项目未使用 |
| **List** | 有序列表 | 可以从两端添加删除 | 消息队列、最新列表 | 本项目未使用 |
| **Set** | 无序集合 | 自动去重 | 标签、好友关系 | 本项目未使用 |
| **ZSet** | 有序集合 | 按分数排序 | 排行榜、权重队列 | 本项目未使用 |

### 2.3 代码示例

```java
// ====== String类型 - 本项目使用示例 ======
// 存储商品库存
String stockKey = "seckill:stock:" + goodsId;  // 例如: seckill:stock:1001
redisTemplate.opsForValue().set(stockKey, 100); // 设置库存为100

// 获取库存
Integer stock = (Integer) redisTemplate.opsForValue().get(stockKey);

// 库存-1（原子操作）
redisTemplate.opsForValue().decrement(stockKey);


// ====== Hash类型 - 示例 ======
// 存储用户信息
String userKey = "user:1001";
redisTemplate.opsForHash().put(userKey, "name", "张三");
redisTemplate.opsForHash().put(userKey, "age", "25");
// 获取
String name = (String) redisTemplate.opsForHash().get(userKey, "name");


// ====== List类型 - 示例 ======
// 消息队列
String queueKey = "order:queue";
redisTemplate.opsForList().rightPush(queueKey, "订单1");
redisTemplate.opsForList().rightPush(queueKey, "订单2");
// 取出（先进先出）
String order = (String) redisTemplate.opsForList().leftPop(queueKey);


// ====== Set类型 - 示例 ======
// 存标签，去重
String tagKey = "product:tags:1001";
redisTemplate.opsForSet().add(tagKey, "手机", "电子产品", "热销");
Set<Object> tags = redisTemplate.opsForSet().members(tagKey);


// ====== ZSet类型 - 示例 ======
// 排行榜
String rankKey = "sales:ranking";
redisTemplate.opsForZSet().add(rankKey, "商品A", 1000); // 销量1000
redisTemplate.opsForZSet().add(rankKey, "商品B", 800);  // 销量800
redisTemplate.opsForZSet().add(rankKey, "商品C", 1200); // 销量1200
// 获取前三名（倒序）
Set<Object> top3 = redisTemplate.opsForZSet().reverseRange(rankKey, 0, 2);
```

### 2.4 通俗理解 - 用生活场景比喻

| 数据结构 | 生活比喻 | 例子 |
|---------|---------|------|
| **String** | 一个箱子 | 抽屉里的一个盒子，可以放任何东西 |
| **Hash** | 一个柜子 | 很多抽屉，每个抽屉有标签（键），里面有东西（值） |
| **List** | 一串珠子 | 冰糖葫芦，可以从两头添加或取下珠子 |
| **Set** | 一个麻袋 | 扔石头进去，同一个石头不能扔两次（自动去重） |
| **ZSet** | 成绩排名表 | 按分数从高到低排好序的成绩单 |

---

## 3. Redis不同数据类型的底层实现

> 为什么Redis的String、List、Hash等操作都这么快？因为底层用了不同的高效数据结构！就像汽车有发动机、飞机有机身一样，不同的数据结构让Redis能高效处理不同类型的数据。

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

图解说明：
- 数据量少的时候，Redis会用"更省空间"的结构
- 数据量大了，Redis会自动切换到"更快"的结构
```

### 3.2 String（字符串）的底层实现

#### 3.2.1 两种实现方式

| 底层实现 | 什么情况下使用 | 存储示例 |
|---------|---------------|---------|
| **SDS (Simple Dynamic String)** | 普通字符串 | "Hello World" |
| **整数** | 纯数字 | 100、2000 |

#### 3.2.2 SDS结构（C语言源码简化版）

```c
// 这就像一个智能盒子
struct sdshdr {
    int len;    // 盒子里装了多少东西（5个字符 = 5）
    int free;   // 盒子里还剩多少空间（3个空格）
    char buf[]; // 实际存放的内容
};
```

**SDS有什么优点？**

| 优点 | 说明 | 对比其他方案 |
|------|------|------------|
| **O(1)获取长度** | 不用数，直接读len | C语言字符串需要遍历 |
| **防止溢出** | 空间不够会先扩展 | C语言可能覆盖其他内存 |
| **减少重分配** | 空间够就不动 | C语言每次修改都要重新分配 |

#### 3.2.3 通俗理解

```
SDS就像一个"智能收纳盒"：
┌─────────────────┐
│ 盒子外面贴标签：   │
│   len = 5      │  <- 一看就知道装了5个东西
│   free = 3     │  <- 还有3个空位
├─────────────────┤
│  盒子里装的东西：  │
│  ┌───────────┐  │
│  │ H e l l o │  │
│  └───────────┘  │
└─────────────────┘

普通C字符串（char[]）：
┌───────────┐
│ H e l l o │  <- 想知道多长？从头数到尾！5个字符
└───────────┘
```

### 3.3 List（列表）的底层实现

#### 3.3.1 quicklist（快速列表）

quicklist是"双向链表" + "压缩列表"的组合，既能快速在两端操作，又能存储很多数据。

```
quicklist结构：
┌─────────────────────────────────────────────────────────┐
│                      quicklist                          │
├─────────────────────────────────────────────────────────┤
│  head ──► [压缩列表1] ──► [压缩列表2] ──► [压缩列表3] ──► tail │
│       ◄────────── 双向链表 ◄──────────                  │
└─────────────────────────────────────────────────────────┘

每个压缩列表可以存多个元素：
压缩列表1: [元素A, 元素B, 元素C, 元素D, 元素E]
压缩列表2: [元素F, 元素G, 元素H]
...
```

**通俗理解：**
> 就像一列**火车**：
> - 每节车厢（压缩列表）可以装很多人
> - 车厢之间用链子连起来（双向链表）
> - 可以在火车头添加车厢（LPUSH）
> - 可以在火车尾添加车厢（RPUSH）
> - 可以在任意位置添加/删除

### 3.4 Hash（哈希）的底层实现

#### 3.4.1 两种实现方式

| 底层实现 | 元素数量 | 特点 |
|---------|---------|------|
| **ziplist（压缩列表）** | < 512个 | 内存紧凑，但查找需要遍历 |
| **hashtable（哈希表）** | >= 512个 | 查询快O(1)，但稍占内存 |

#### 3.4.2 通俗理解

```
ziplist（压缩列表）：
┌────┬────┬────┬────┬────┬────┐
│key1│val1│key2│val2│key3│val3│  <- 所有数据挤在一起
└────┴────┴────┴────┴────┴────┘
 优点：节省内存
 缺点：找数据要从头遍历（像翻抽屉）

hashtable（哈希表）：
┌──────────────┐
│   索引目录    │
├──────────────┤
│ "name"  ──►  张三的位置  │
│ "age"   ──►  25的位置    │
│ "city"  ──►  北京的位置   │
└──────────────┘
 优点：一问就知道在哪（O(1)）
 缺点：需要额外空间存目录
```

### 3.5 Set（集合）的底层实现

#### 3.5.1 两种实现方式

| 底层实现 | 元素类型 | 特点 |
|---------|---------|------|
| **intset（整数集合）** | 纯整数 | 内存极小，但查找需要遍历 |
| **hashtable（哈希表）** | 任意类型 | 查询快O(1) |

#### 3.5.2 通俗理解

```
intset（整数集合）：
┌────┬────┬────┬────┐
│ 1  │ 3  │ 5  │ 7  │  <- 自动按大小排序的整数数组
└────┴────┴────┴────┘
 优点：特别省内存
 缺点：只能存整数，找东西要遍历

hashtable（哈希表）：
┌──────────────┐
│     名字       │
├──────────────┤
│ "张三"  ──►  1 │
│ "李四"  ──►  1 │  <- 值没有实际意义，只表示存在
│ "王五"  ──►  1 │
└──────────────┘
 优点：可以存任何类型，找得快
 缺点：比intset占内存
```

### 3.6 ZSet（有序集合）的底层实现

#### 3.6.1 两种实现方式

| 底层实现 | 元素数量 | 特点 |
|---------|---------|------|
| **ziplist（压缩列表）** | < 128个 | 内存紧凑 |
| **skiplist + hashtable** | >= 128个 | 查询和排序都很快 |

#### 3.6.2 跳表（skiplist）是什么？

**跳表**是一种"分层索引"的数据结构，可以快速定位数据。

```
skiplist结构（跳表）：

Level 3（最高层，最稀疏）: ────────────► [5] ────────────────────►  (只存大节点)
Level 2:                     ────► [3] ──────► [5] ──────────►
Level 1（最底层，最密集）: ──► [1] ──► [2] ──► [3] ──► [4] ──► [5] ──►

找4的过程：
1. 从Level 3开始：5 > 4太大了，往下跳
2. Level 2: 3 < 4，继续往前；5 > 4，再往下跳
3. Level 1: 1<4 -> 2<4 -> 3<4 -> 4 找到啦！

查找过程：从高层往低层跳，就像查字典的目录
```

**通俗理解：**
> 想象你在一个图书馆找一本书：
> - **没有索引**：从第一排开始一本一本找（很慢）
> - **有索引**：
>   - 先看楼层指示牌（最高层）：科技区在3楼，文学区在2楼
>   - 去3楼后，看书架标签（中间层）：计算机类在305房间
>   - 去305房间后，看书脊（最底层）：按字母顺序找《Redis实战》
>   
> 跳表就是这种"先大概定位，再精确查找"的结构！

### 3.7 数据类型选择策略 - Redis自动选择

Redis会根据数据量自动选择最合适的底层实现：

| 数据量 | String | List | Hash | Set | ZSet |
|--------|--------|------|------|-----|------|
| 少量数据 | SDS | ziplist | ziplist | intset | ziplist |
| 大量数据 | SDS | quicklist | hashtable | hashtable | skiplist |

**这就像搬家：**
- 东西少：一辆车就够了
- 东西多：需要货车 + 仓库

---

## 4. Redis持久化

### 4.1 概念 - 为什么需要持久化？

Redis的数据是存在**内存**里的，就像把数据写在沙子上：
- **优点**：读写超快
- **缺点**：断电就没了（内存断电丢失数据）

**持久化**就是"把数据写进石头里"，断电也不丢失。

### 4.2 两种持久化方式对比

| 方式 | 全称 | 原理 | 优点 | 缺点 | 本项目配置 |
|------|------|------|------|------|-----------|
| **RDB** | Redis DataBase | 定时"拍照"，保存完整数据 | 恢复快、文件小 | 可能丢失最近的数据 | ✅ 使用 |
| **AOF** | Append Only File | 记录所有写操作"日记" | 数据完整性高 | 文件大、恢复稍慢 | ✅ 使用 |

### 4.3 通俗理解

```
RDB（快照/拍照）：
  就像你玩《塞尔达传说》时：
  - 某个时间点 -> 拍一张照片（保存进度）
  - 以后可以随时"读档"到这个时间点
  - 但两次拍照之间的进度会丢失

AOF（日记）：
  就像写日记：
  - 每天把做的事情都记下来
  - 即使过了很多天，看日记也能知道发生了什么
  - 但日记会比照片（快照）厚很多
```

### 4.4 本项目配置

```yaml
# docker-compose.yml
command: redis-server --maxmemory-policy allkeys-lru --appendonly yes --save 60 1 --save 300 10
```

**配置说明：**

| 参数 | 含义 | 本项目值 |
|------|------|---------|
| `--appendonly yes` | 开启AOF持久化 | 开启 |
| `--save 60 1` | 60秒内有1次操作就保存RDB | ✅ |
| `--save 300 10` | 300秒内有10次操作就保存RDB | ✅ |
| `--maxmemory-policy allkeys-lru` | 内存淘汰策略 | LRU |

### 4.5 如何选择？

| 场景 | 推荐方式 | 原因 |
|------|---------|------|
| 数据不太重要，允许少量丢失 | RDB | 简单、快速 |
| 数据很重要，不能丢失 | RDB + AOF | 双重保险 |
| 服务器内存小 | RDB | AOF文件太大 |

---

## 5. Redis过期策略与内存淘汰

### 5.1 过期策略 - 数据为什么会消失？

当你给Redis数据设置了"过期时间"，Redis会用以下方式删除过期数据：

| 策略 | 怎么工作 | 优点 | 缺点 |
|------|---------|------|------|
| **定时删除** | 雇个人看着闹钟，时间到了就删 | 内存及时释放 | CPU占用高 |
| **惰性删除** | 要用的时候才检查，过期就删 | CPU友好 | 过期数据占内存 |
| **定期删除** | 隔一段时间抽查删除 | 平衡方案 | 需要合理配置 |

**本项目使用：惰性删除 + 定期删除的组合**

### 5.2 内存淘汰策略 - 内存满了怎么办？

当Redis内存用完了，需要删除一些数据来腾出空间：

| 策略 | 说明 | 适用场景 |
|------|------|---------|
| **noeviction** | 不淘汰，直接报错 | 不推荐 |
| **volatile-lru** | 只删有过期时间的，用LRU算法 | 缓存场景 |
| **allkeys-lru** | 所有key都用LRU算法删 | **本项目使用** |
| **volatile-random** | 随机删有过期时间的 | 不推荐 |
| **allkeys-random** | 随机删所有 | 不推荐 |
| **volatile-ttl** | 删掉TTL最短的（快过期的） | 不推荐 |

### 5.3 通俗理解 - 就像冰箱管理

**过期策略（食品保质期）：**

```
定时删除 = 超市员工每隔2小时检查一遍食品，过期的就扔掉
  优点：不会有过期食品占地方
  缺点：太累了，要经常检查（CPU开销大）

惰性删除 = 顾客买食品时自己看保质期，过期就不买
  优点：没人查就不费劲
  缺点：可能有很多过期食品还没被发现

定期删除 = 每天晚上打烊前检查一遍
  优点：折中方案
  缺点：需要合理安排检查频率
```

**内存淘汰策略（冰箱装满了）：**

```
LRU = Least Recently Used（最近最少使用）
  就像清理冰箱：
  - 先看哪个东西最久没吃了（LRU）
  - 扔掉那个
  - 本项目使用这个策略！

Random = 随机扔一个
  简单粗暴，可能把常用的东西扔了

TTL = 扔掉快过期的
  就像扔食品时优先扔快过期的
```

### 5.4 代码位置

```java
// docker-compose.yml
command: redis-server --maxmemory-policy allkeys-lru
```

---

## 6. Redis事务

### 6.1 概念 - 什么是事务？

**事务**就是"一组操作，要么全部成功，要么全部失败"。

**例子：转账**
```
转账100元：
  1. 我的账户 -100元
  2. 你的账户 +100元
  
这两个操作必须一起成功！
如果第一步成功但第二步失败，钱就消失了（不行！）
```

### 6.2 Redis事务命令

| 命令 | 说明 | 比喻 |
|------|------|------|
| **MULTI** | 开启事务 | 说"开始转账" |
| **EXEC** | 执行事务 | 说"确认转账" |
| **DISCARD** | 取消事务 | 说"取消，不转了" |
| **WATCH** | 监视key，事务开始前检查 | "在转账期间，不许别人动我的账户" |

### 6.3 本项目使用 - 乐观锁

```java
// 位置: RedisUtil.java:94
// 使用WATCH实现乐观锁
redisTemplate.watch(key);  // 监视这个key

redisTemplate.execute(new SessionCallback<Object>() {
    @Override
    public Object execute(RedisOperations operations) {
        operations.multi();  // 开始事务
        updateFun.run();     // 执行操作
        // 如果key被修改了，exec返回null（事务失败）
        return operations.exec();
    }
});
```

### 6.4 通俗理解

**悲观锁 vs 乐观锁：**

```
悲观锁（传统方式）：
  - 就像去银行取钱：
  - 先把门锁上（加锁）
  - 办业务
  - 开门走人（释放锁）
  - 别人只能在外面等着
  
  缺点：如果很多人要用，要等很久
  
乐观锁（Redis WATCH）：
  - 就像网上抢票：
  - 先看好有没有票（检查）
  - 立刻点击购买（执行）
  - 如果被别人抢走了（检查失败），只能重来
  
  优点：不用等，可以很多人同时试
```

---

## 7. Redis分布式锁

### 7.1 什么是分布式锁？

在**单机系统**中，一个程序只有一个进程，普通的锁（synchronized）就能解决问题。

但在**分布式系统**中，一个服务可能部署在多台服务器上：

```
单机系统：
  请求1 -> 服务器1 -> 加锁 -> 办业务 -> 释放锁
  请求2 -> 服务器1 -> 等锁 -> 加锁 -> 办业务 -> 释放锁
  
分布式系统（问题来了！）：
  请求1 -> 服务器1 -> 加锁 -> 办业务
  请求2 -> 服务器2 -> 加锁 -> 办业务  （服务器2不知道服务器1加了锁！）
  
结果：两个人同时买到了同一件商品（超卖！）```
```

**分布式锁**就是跨服务器的"同步机制"，保证同一时间只有一个服务器能操作。

### 7.2 本项目实现

#### 7.2.1 接口定义
```java
// 位置: lock/DistributedLock.java:16
public interface DistributedLock {
    // 尝试获取锁
    boolean tryLock(String lockKey, long expireTime);
    // 尝试获取锁（带等待时间）
    boolean tryLock(String lockKey, long expireTime, long waitTime);
    // 释放锁
    boolean unlock(String lockKey);
}
```

#### 7.2.2 Redisson实现（推荐）
```java
// 位置: lock/RedissonDistributedLock.java:28
@Override
public boolean tryLock(String lockKey, long expireTime, long waitTime) {
    String fullKey = LOCK_PREFIX + lockKey;  // 加个前缀区分
    RLock lock = redissonClient.getLock(fullKey);  // 获取锁对象
    try {
        // 尝试获取锁：
        // - waitTime: 等这么久还拿不到就放弃（毫秒）
        // - expireTime: 自动过期时间（毫秒），防止死锁
        return lock.tryLock(waitTime, expireTime, TimeUnit.MILLISECONDS);
    } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        return false;
    }
}
```

#### 7.2.3 业务中使用（防止超卖）
```java
// 位置: SeckillServiceImpl.java:91
public Long seckill(Long userId, Long goodsId) {
    // 1. 生成锁的key（每个商品一把锁）
    String lockKey = "seckill:lock:" + goodsId;
    
    // 2. 尝试获取锁（等100ms，拿不到就算了）
    boolean lockAcquired = distributedLock.tryLock(
        lockKey, 
        SECKILL_EXPIRE_TIME,  // 锁过期时间：3600秒
        SECKILL_WAIT_TIME     // 等待时间：100毫秒
    );

    // 3. 没拿到锁，说明别人正在操作这个商品
    if (!lockAcquired) {
        return 0L;  // 返回0，表示"排队中"
    }

    try {
        // 4. 拿到锁了，开始处理业务
        // 扣库存、创建订单等...
        
        // 5. 库存扣减
        Long remainingStock = redisTemplate.opsForValue().decrement(stockKey);
        
        // 6. 创建订单
        Order order = createOrder(userId, goods);
        
        return order.getId();
        
    } finally {
        // 7. 非常重要！一定要释放锁
        distributedLock.unlock(lockKey);
    }
}
```

### 7.3 分布式锁的要点

| 要点 | 说明 | 重要性 |
|------|------|--------|
| **原子性** | 获取锁和释放锁必须是原子操作 | ⭐⭐⭐ 必须 |
| **可重入** | 同一线程可以多次获取锁 | ⭐⭐ 重要 |
| **过期时间** | 设置锁的自动过期，防止死锁 | ⭐⭐⭐ 必须 |
| **公平性** | 按照请求顺序获取锁 | ⭐ 可选 |

### 7.4 通俗理解

**场景：公共厕所**
```
单机系统（一个人用）：
  一个人进去 -> 锁门 -> 办完 -> 开锁 -> 出来
  
分布式系统（多个人在不同的坑位）：
  坑位1 <- 服务器1 <- 用户A  ✓ 加锁成功
  坑位2 <- 服务器2 <- 用户B  ✓ 加锁成功（不同商品，不同锁）
  坑位1 <- 服务器3 <- 用户C  ✗ 等用户A用完
  
注意：不同商品是不同的锁！
  seckill:lock:1001  (商品1001的锁)
  seckill:lock:1002  (商品1002的锁)
  买1001和买1002的人可以同时买，不冲突
```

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
// 位置: SeckillServiceImpl.java:233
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
// 位置: SeckillServiceImpl.java:208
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
// 位置: SeckillServiceImpl.java:237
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
// 位置: RedisUtil.java:36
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

## 12. Redis在秒杀场景的高级应用

> Redis在秒杀等高并发场景下不仅仅用作缓存，还有很多强大的功能。本章节详细介绍Redis在秒杀场景中的10大应用。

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
// 位置: service/RateLimitService.java:38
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
// 位置: service/CounterService.java:43
public long incrementPv(String pageId) {
    String key = PV_KEY + pageId + ":" + getTodayKey();  // 例如: pv:seckill:20240101
    Long count = redisTemplate.opsForValue().increment(key);  // +1
    redisTemplate.expire(key, 7, TimeUnit.DAYS);  // 保留7天
    return count != null ? count : 0;
}

// ====== UV统计（Set自动去重） ======
// 位置: service/CounterService.java:62
public long addUv(Long userId, String pageId) {
    String key = UV_KEY + pageId + ":" + getTodayKey();
    Long count = redisTemplate.opsForSet().add(key, userId.toString());
    return count != null ? count : 0;
}

// ====== HyperLogLog统计 ======
// 位置: service/CounterService.java:119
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
// 位置: service/MessageQueueService.java:38
public boolean sendSeckillMessage(Long userId, Long goodsId) {
    String queueKey = QUEUE_KEY + goodsId;
    String message = userId + ":" + goodsId + ":" + System.currentTimeMillis();
    
    Long size = redisTemplate.opsForList().rightPush(queueKey, message);
    return size != null;
}

// ====== 延迟消息队列（Sorted Set实现） ======
// 位置: service/MessageQueueService.java:139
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
// 位置: service/RankingService.java:31
public void incrementGoodsSales(Long goodsId, double increment) {
    String rankingKey = GOODS_RANKING_KEY + "sales";
    // ZSet自动按分数排序
    redisTemplate.opsForZSet().incrementScore(rankingKey, goodsId.toString(), increment);
}

// ====== 获取前N名 ======
// 位置: service/RankingService.java:50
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
// 位置: service/CaptchaService.java:38
public String generateSmsCaptcha(String phone, String ip) {
    // 1. 检查获取次数（防刷）
    if (!checkCaptchaCount(ip)) {
        return null;  // 获取太频繁
    }
    
    // 2. 生成6位数字验证码
    String captcha = String.format("%06d", new Random().nextInt(999999));
    
    // 3. 存Redis，5分钟过期
    String key = CAPTCHA_KEY + "sms:" + phone;
    redisTemplate.opsForValue().set(key, captcha, 5, TimeUnit.MINUTES);
    
    // 4. 发送短信（实际项目调用短信平台）
    // sendSms(phone, captcha);
    
    return captcha;
}
```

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
// 位置: service/OrderIdGeneratorService.java:33
public String generateOrderId() {
    // 1. 获取时间戳
    long timestamp = System.currentTimeMillis();
    
    // 2. Redis原子递增获取序列号
    String dateKey = ORDER_ID_KEY + getTodayKey();
    Long sequence = redisTemplate.opsForValue().increment(dateKey);
    
    // 3. 拼接订单号
    // 格式：时间戳 + 业务标识 + 序列号 + 随机数
    int random = new Random().nextInt(100);
    String orderId = String.format("%d1000%09d%02d", 
        timestamp, sequence, random);
    
    return orderId;
}
```

### 12.7 秒杀场景Redis功能汇总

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

## 附录：常见问题

### Q1: Redis和MySQL如何选？

| 存储 | 特点 | 适用场景 |
|------|------|---------|
| Redis | 内存数据库，速度快 | 缓存、计数器、排行榜、分布式锁 |
| MySQL | 磁盘数据库，支持SQL | 持久化存储、复杂查询、事务 |

**最佳实践：Redis + MySQL组合**
- 热点数据放Redis（加速访问）
- 全部数据存MySQL（持久化）

### Q2: 如何保证Redis数据不丢失？

1. 开启AOF持久化（`appendonly yes`）
2. 配置主从复制（数据备份）
3. 定期备份（灾备）

### Q3: Redis集群和哨兵如何选？

| 场景 | 推荐方案 |
|------|---------|
| 数据量大，需要水平扩展 | Redis Cluster |
| 数据量小，要求高可用 | Redis Sentinel |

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
| 7 | **数据一致性** | 定时对账 | `DataConsistencyService.java` |
| 8 | **响应速度** | 异步下单 | `SeckillServiceImpl.java` |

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

## 技术栈

- Spring Boot 3.2.0
- Spring Data JPA
- Spring Data Redis
- Redisson（分布式锁）
- MySQL 8.0
- Redis 7.x

---

## 快速开始

### 1. 启动服务

```bash
# 启动Redis服务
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
# 运行所有测试
mvn test

# 运行集成测试（真实Redis+MySQL）
mvn test -Dtest=SeckillServiceIntegrationTest
```

---

**作者**: lvdaxianer  
**项目地址**: https://gitee.com/middleware-scenario/redis.git
