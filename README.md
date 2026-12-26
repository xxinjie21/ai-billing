# ai-billing

<div align="center">

![JDK](https://img.shields.io/badge/JDK-21-blue.svg?style=flat-square)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.4.5-brightgreen.svg?style=flat-square)
![MyBatis-Plus](https://img.shields.io/badge/MyBatis--Plus-3.5.7-orange.svg?style=flat-square)
![MySQL](https://img.shields.io/badge/MySQL-8.0%2B-blue.svg?style=flat-square)
![Redis](https://img.shields.io/badge/Redis-7-red.svg?style=flat-square)
![Vue 3](https://img.shields.io/badge/Vue-3-42b883.svg?style=flat-square&logo=vue.js)
![Vite](https://img.shields.io/badge/Vite-5-646cff.svg?style=flat-square&logo=vite)

**AI 用量与成本治理台**

</div>

---

## 项目介绍

ai-billing 由原「医保核销系统」改造而来：保留分层骨架（Controller → Service → Mapper、统一 `Result`、
全局异常处理、JWT 登录、Vue 3 前端壳），删除全部保险业务域，替换为 AI 调用成本治理。

解决的问题：多项目共用大模型后，**谁（科室/用户）在哪个功能上花了多少 token、多少钱**没人说得清，
额度超支只能事后发现。本系统提供：

- **用量上报**：内部调用方上报每次 AI 调用（模型、token 数、成本），按 `requestId` 幂等，重复上报不重复计费。
- **额度治理**：按科室/用户 + 周期分配额度，预扣（reserve）→ 提交（commit）或释放（release）；
  预扣用条件更新 `used + amount <= total`，并发下不超卖。
- **统计看板**：只读日聚合表，按日期/科室/功能查看调用量、token 与成本。

## 技术栈

| 层 | 选型 |
| --- | --- |
| 后端 | Java 21、Spring Boot 3.4.5、MyBatis-Plus 3.5.7、MySQL 8+、Redis（Redisson）、RabbitMQ（可选） |
| 前端 | Vue 3、Vite 5、Element Plus、Pinia、Vue Router |
| 测试 | JUnit 5 + Spring Boot Test（集成测试连真实 MySQL/Redis） |
| 文档 | springdoc-openapi（Swagger UI） |

## 数据模型（5 张治理表）

| 表 | 作用 | 关键约束 |
| --- | --- | --- |
| `ai_usage` | AI 调用明细 | `uk_usage_request(request_id)`：幂等键 |
| `ai_quota` | 按 scope + 周期的额度 | `uk_quota_scope` 唯一；`used` 条件更新 |
| `ai_quota_ledger` | 额度流水（reserve/commit/release/adjust） | `uk_ledger_request_type`：防重复 |
| `ai_usage_daily` | 日聚合（看板只读它） | `uk_daily(stat_date, dept_id, feature)` |
| `alert_log` | 告警记录 | `idx_alert_time` |

另有 3 张基础设施表：`user`、`operation_log`、`mq_outbox`。

建表脚本：`ai-billing/docs/ai_billing_schema.sql`（不使用 Flyway，库可随时重建）。

## API 接口

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/api/user/login` | 登录（返回 token） |
| POST | `/api/user/sign` | 注册 |
| POST | `/api/usage/report` | 上报用量（幂等） |
| POST | `/api/quota/reserve` | 预扣额度 |
| POST | `/api/quota/commit` | 提交预扣（幂等） |
| POST | `/api/quota/release` | 释放预扣（幂等） |
| GET | `/api/quota/list` | 额度列表（按 `scopeType` / `period` 过滤） |
| GET | `/api/stats/usage?groupBy=day\|dept\|feature` | 用量统计 |

除登录/注册外，请求头需带 `token`。Swagger UI：`http://localhost:8080/swagger-ui.html`。

## 快速开始

依赖本机已有容器（优先复用，端口不得冲突）：`windows-mysql:3306`、`windows-redis:6379`。
没有中间件时用 `docker-compose.standalone.yml` 自带一套。

```powershell
# 1. 建库建表（复用 windows-mysql；Redis 容器若启用 requirepass，默认密码 123456）
docker exec windows-mysql mysql -uroot -p123456 -e "CREATE DATABASE IF NOT EXISTS ai_billing DEFAULT CHARACTER SET utf8mb4;"
docker cp ai-billing/docs/ai_billing_schema.sql windows-mysql:/tmp/schema.sql
docker exec windows-mysql sh -c 'mysql -uroot -p123456 --default-character-set=utf8mb4 ai_billing < /tmp/schema.sql'

# 1.1 可选：导入演示数据（管理员 13900000000 / admin123，3 条额度，6 天日聚合）
docker cp ai-billing/docs/ai_billing_demo_data.sql windows-mysql:/tmp/demo.sql
docker exec windows-mysql sh -c 'mysql -uroot -p123456 --default-character-set=utf8mb4 ai_billing < /tmp/demo.sql'

# 2. 后端（JDK 21）
cd ai-billing
$env:JAVA_HOME='F:\jdk21'
.\mvnw.cmd spring-boot:run

# 3. 前端
cd frontend
npm install
npm run dev   # http://localhost:3000，/api 代理到 8080
```

## 验收结果

| 验收项 | 测试 | 结果 |
| --- | --- | --- |
| 同一 requestId 两次 = 一行明细、cost 只加一次 | `UsageReportIdempotencyTest` | ✅ |
| 100 并发抢 total=10 → 恰好 10 成功、used=10、流水 10 行 | `QuotaConcurrencyTest` | ✅ |
| 日聚合与明细求和误差 0 | `UsageDailyReconciliationTest` | ✅ |

```powershell
cd ai-billing
$env:JAVA_HOME='F:\jdk21'
.\mvnw.cmd test
```

纯单测 / MockMvc 切片测试不依赖 MySQL/Redis：覆盖用量/额度/统计/用户服务、5 个控制器、`UserInfoInterceptor` 鉴权与 `ApiPrefixFilter`、`AiBillingProperties` 计价、`AiUsageCollector` 及 `@AiMetered` 切面；上述 3 个验收集成测试与 `AiBillingPropertiesBindingTest` 仍需本机中间件或 CI 容器。

## 项目结构

```
ai-billing/
├── ai-billing/                  # Spring Boot 后端
│   ├── docs/ai_billing_schema.sql
│   └── src/
│       ├── main/java/com/xxj/aibilling/
│       │   ├── common/          # Result、异常、JWT、AOP 审计、MQ Outbox、拦截器
│       │   ├── config/          # MyBatis、RabbitMQ、Redisson、异步线程池
│       │   ├── controller/      # user / usage / quota / stats / audit
│       │   ├── domain/          # po / dto / vo
│       │   ├── mapper/
│       │   └── service/         # 接口 + impl
│       └── test/java/           # 3 个验收集成测试
├── frontend/                    # Vue 3 + Element Plus（用量 / 额度 / 看板）
├── docker-compose.yml           # 复用宿主机中间件
├── docker-compose.standalone.yml
└── .github/workflows/ci.yml     # 后端测试 + 前端构建
```

## 设计取舍

- **幂等靠唯一索引，不靠先查后写**：并发下「查完再写」两个请求都能查到不存在，唯一索引才是最终防线。
- **额度用条件 UPDATE**：`UPDATE ... WHERE used + :amount <= total`，InnoDB 行锁串行化并发请求，
  影响行数为 1 才算成功；`version` 乐观锁字段保留给后续扩展。
- **看板只读聚合表**：明细表只增不扫，日聚合在同一个事务里 upsert，保证对账零误差。
- **金额全链路 `DECIMAL(18,6)` + `BigDecimal`**：禁止 double。
- **前端风格**：复用 tcm-ehr 前端的墨绿/赭石/宣纸中式主题。
