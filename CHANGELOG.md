# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Added
- 完善订单超时和数据一致性功能 (b0130b2)

- 完善秒杀系统核心功能 (cf84e2b)

### Changed
- 异步创建订单，加快秒杀响应速度 (c351316)

- Lua脚本实现库存扣减+一人一单原子操作 (bd40151)

### Changed
- 使用Lua脚本优化秒杀性能 (2200eb4)

- 添加并发测试用例，验证多线程秒杀场景 (5aef393)

### Changed
- 修复Code Review发现的问题 (1658b4b)

- 完善README每个知识点的详细讲解 (f408968)

### Added
- 添加集成测试，使用真实MySQL和Redis进行测试 (e5686fa)

- 移除docker-compose中的MySQL，使用本地MySQL (852f788)

### Changed
- 更新README增加Redis原理详解 (b20b1f6)

- 升级Spring Boot 3.x和JDK 21 (91695c6)

### Added
- Redis秒杀场景高级应用 (7e78e3d)

- 更新README为Redis完整教程 (06ac0e9)

### Added
- 更新Redis配置增加内存淘汰策略 (a2f3c24)

- 增加Redis优化功能 (ba8aa33)

### Fixed
- 修改Redis端口为6380避免冲突 (e5713db)

- 实现Spring+Redis电商秒杀系统 (ed3865d)

