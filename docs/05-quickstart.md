# 快速开始

> 本文档介绍项目的快速启动方式、技术栈和接口测试方法。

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

## 技术栈

- Spring Boot 3.2.0
- Spring Data JPA
- Spring Data Redis
- Redisson（分布式锁）
- MySQL 8.0
- Redis 7.x

---

[返回目录](./README.md)
