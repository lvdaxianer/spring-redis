# Spring Redis E-commerce Seckill System

> A practical tutorial for learning Redis through e-commerce seckill scenarios. Even if you've never used Redis before, you can learn its core concepts through this project.

## Quick Navigation

| Category | Content |
|----------|---------|
| **Getting Started** | [Quick Start](./docs/05-quickstart.md#quick-start) |
| **Tech Stack** | [Tech Stack](./docs/05-quickstart.md#技术栈) |
| **Core Code** | [Seckill Flow](./docs/04-project-architecture.md#132-秒杀流程) |
| **Performance Test** | [Load Testing](./docs/04-project-architecture.md#147-压测建议) |

---

## Project Overview

This is a high-concurrency e-commerce seckill (flash sale) system built with Spring Boot and Redis. It demonstrates various Redis advanced features and best practices for handling seckill scenarios.

### Core Features

- **Seckill Core** - Prevent overselling with Lua scripts
- **Distributed Lock** - Redisson implementation
- **Rate Limiting** - Token bucket algorithm
- **Message Queue** - Redis Stream for async order processing
- **Data Consistency** - Scheduled reconciliation
- **Captcha** - IP-based segmented locking

### Architecture

```
                                    ┌─────────────┐
                                    │   Frontend  │
                                    └──────┬──────┘
                                           │
                                    ┌──────▼──────┐
                                    │   Nginx     │ Load Balance
                                    └──────┬──────┘
                                           │
                   ┌───────────────────────┼───────────────────────┐
                   │                       │                       │
            ┌──────▼──────┐        ┌──────▼──────┐        ┌──────▼──────┐
            │  Spring     │        │  Spring     │        │  Spring     │
            │  Instance1  │        │  Instance2  │        │  Instance3  │
            └──────┬──────┘        └──────┬──────┘        └──────┬──────┘
                   │                       │                       │
                   └───────────────────────┼───────────────────────┘
                                            │
                           ┌────────────────┼────────────────┐
                           │                │                │
                    ┌──────▼──────┐  ┌──────▼──────┐  ┌──────▼──────┐
                    │    Redis    │  │    Redis    │  │    Redis    │
                    │ (Cache/Lock)│  │  (Slave)    │  │  (Slave)    │
                    └─────────────┘  └──────────────┘  └──────────────┘
                           │
                    ┌──────▼──────┐
                    │   MySQL     │
                    └─────────────┘
```

### Project Structure

```
spring-redis/
├── docs/                          # Documentation
│   ├── 01-redis-basics.md        # Redis Basics
│   ├── 02-redis-advanced.md       # Redis Advanced
│   ├── 03-seckill-advanced.md    # Seckill Applications
│   ├── 04-project-architecture.md  # Architecture
│   └── 05-quickstart.md          # Quick Start
├── src/
│   └── main/
│       ├── java/com/seckill/
│       │   ├── config/            # Configuration
│       │   ├── consumer/          # Message Consumer
│       │   ├── controller/        # Controllers
│       │   ├── lock/              # Distributed Lock
│       │   ├── model/             # Entities
│       │   ├── repository/         # Repositories
│       │   └── service/           # Business Services
│       └── resources/
│           └── application.yml
├── docker-compose.yml             # Redis Service
├── pom.xml                        # Maven Config
└── README.md                      # Chinese Docs (Default)
```

---

## Documentation Languages

- **中文文档**: [README.md](./README.md) (Default)
- **English Docs**: [README_en.md](./README_en.md)

---

## Quick Start

```bash
# Clone project
git clone https://gitee.com/middleware-scenario/redis.git
# or
git clone https://github.com/lvdaxianer/spring-kafka.git

# Start Redis
docker-compose up -d

# Start application
mvn spring-boot:run
```

### API Testing

```bash
# Get seckill goods list
curl http://localhost:8080/seckill/list

# Execute seckill
curl -X POST "http://localhost:8080/seckill/2001?userId=1001"

# Query seckill result
curl "http://localhost:8080/seckill/result/2001?userId=1001"
```

---

## Tech Stack

- Spring Boot 3.2.0
- Spring Data JPA
- Spring Data Redis
- Redisson (Distributed Lock)
- MySQL 8.0
- Redis 7.x

---

## Key Features

### 1. Prevent Overselling
Lua script ensures atomic stock decrement:
```lua
if tonumber(stock) <= 0 then return -2 end
redis.call('decr', KEYS[1])
return 1
```

### 2. Rate Limiting
Token bucket algorithm with Redis:
```java
rateLimitService.tryAcquireByIp(ip, 10, 1);
rateLimitService.tryAcquireByUser(userId, 20, 1);
```

### 3. Message Queue
Redis Stream for async order processing:
```java
messageQueueService.sendOrderMessage(userId, goodsId, orderId, price);
```

### 4. Data Consistency
Scheduled reconciliation every 5 minutes:
```java
@Scheduled(fixedRate = 300000)
public void checkDataConsistency() { ... }
```

---

## Load Testing

```bash
# Using wrk
wrk -t12 -c400 -d10s http://localhost:8080/seckill/2001?userId=1001

# Parameters:
# -t12: 12 threads
# -c400: 400 connections
# -d10s: 10 seconds duration
```

---

## Author

**lvdaxianer**

- Gitee: https://gitee.com/middleware-scenario/redis
- GitHub: https://github.com/lvdaxianer/spring-kafka
