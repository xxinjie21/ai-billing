# ai-billing

<div align="center">

![JDK](https://img.shields.io/badge/JDK-21-blue.svg?style=flat-square)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.4.5-brightgreen.svg?style=flat-square)
![MySQL](https://img.shields.io/badge/MySQL-8.0%2B-blue.svg?style=flat-square)
![Redis](https://img.shields.io/badge/Redis-7-red.svg?style=flat-square)
![Vue 3](https://img.shields.io/badge/Vue-3-42b883.svg?style=flat-square&logo=vue.js)
![Vite](https://img.shields.io/badge/Vite-5-646cff.svg?style=flat-square&logo=vite)
![License](https://img.shields.io/badge/License-MIT-yellow.svg?style=flat-square)

**AI 用量与成本治理台 · AI Usage & Cost Governance Platform**

</div>

---

## 一句话定位

面向多项目、多科室共用大模型场景的**用量计量 + 额度治理 + 成本看板**后端与配套管理台：
调用方只上报 token，服务端按模型单价计价，靠数据库唯一索引与条件更新保证幂等和不超扣。

## 核心亮点

- **额度三段式**：`reserve → commit | release`，每次状态迁移写一条 `ai_quota_ledger` 流水，流水以 `(request_id, change_type)` 唯一索引防重。
- **并发不超扣**：预扣执行条件更新 `UPDATE ai_quota SET used = used + ? ... WHERE id = ? AND used + ? <= total`，影响行数为 1 才算成功；释放用 `used - ? >= 0` 兜底。`QuotaConcurrencyTest` 用 100 并发抢 `total=10` 验证恰好 10 次成功。
- **上报幂等**：用量上报直接 `INSERT ai_usage`，依赖 `uk_usage_request(request_id)` 拦截重复；明细与日聚合 `ai_usage_daily` 在同一事务内落库，日聚合用 `ON DUPLICATE KEY UPDATE` 原子累加，对账零误差。
- **服务端计价**：调用方不传 `cost` 时，由 `AiBillingProperties` 按「模型 × 输入/输出单价（每 1000 token 元价）」计算，匹配顺序为精确 → 去分隔符归一化 → 最长前缀 → 默认价，金额全链路 `BigDecimal` + `DECIMAL(18,6)`。
- **SDK 自动采集**：业务方法加 `@AiMetered(feature = "...", model = "...")`，切面从返回值读取 token（读不到按字符数粗估），交给 `aiUsageExecutor` 线程池异步入库；计量失败只记 WARN，不影响业务主流程。
- **可验证的测试**：15 个不依赖 MySQL/Redis 的单测 / MockMvc 切片测试类共 **152** 个用例；另有 4 个依赖真实 MySQL/Redis 的集成测试类（幂等、对账、并发、配置绑定）。

## 解决的问题与使用场景

多个 AI 能力（病历质控、医疗问答、报告解读等）共用大模型账号时，常见三个问题：

1. **用量说不清**：谁（科室/用户）在哪个功能上用了哪个模型、消耗多少 token、花了多少钱，只能翻各家平台的账单。
2. **额度管不住**：给科室或用户分配月度/日度预算后，只能在事后发现超支；并发调用下「先查余额再扣减」会超卖。
3. **接入成本高**：每个业务系统各自写上报代码，字段口径、重试幂等各不一样。

ai-billing 的做法：

| 场景 | 接入方式 |
| --- | --- |
| Java 业务方法调用大模型 | 加 `@AiMetered` 注解，自动采集并异步上报（见 [docs/SDK.md](docs/SDK.md)） |
| 批处理 / 异步任务 | 调用 `IUsageService.report(...)`，自备稳定的 `requestId` 作为幂等键 |
| Python / Node / Go 等非 Java 调用方 | `POST /api/usage/report` 上报 token，金额交给服务端算 |
| 预算控制 | `reserve` 预扣 → 调用成功 `commit`，失败 `release` 退回额度 |
| 成本查看 | 管理台「用量看板」按日期 / 科室 / 功能查看调用量、token 与成本 |

## 技术栈

| 层 | 选型（版本来自 `pom.xml` / `package.json`） |
| --- | --- |
| 后端 | Java 21、Spring Boot 3.4.5、MyBatis-Plus 3.5.7、MySQL 8+（`mysql-connector-j`）、Redis（Spring Data Redis + Redisson 3.27.2）、RabbitMQ（spring-boot-starter-amqp）、JJWT 0.12.6、springdoc-openapi 2.8.5 |
| 前端 | Vue 3.4、Vite 5、TypeScript 5.3、Element Plus 2.5、Pinia 2.1、Vue Router 4.2、ECharts 5.6、Axios 1.6 |
| 测试 | JUnit 5、Mockito、MockMvc standalone、Spring Boot Test |
| 构建 | Maven Wrapper（`mvnw` / `mvnw.cmd`）、npm |

## 架构

```mermaid
flowchart LR
    subgraph Callers["调用方"]
        SDK["Java SDK<br/>@AiMetered 切面<br/>AiUsageCollector"]
        HTTP["HTTP 调用方<br/>/api/usage/report"]
        SPA["Vue 3 管理台<br/>用量上报 / 额度管理 / 用量看板"]
    end

    subgraph Backend["ai-billing 后端（Spring Boot）"]
        FILTER["ApiPrefixFilter<br/>剥离 /api 前缀"]
        INTER["UserInfoInterceptor<br/>校验 header token（Redis）"]
        CTRL["Controller<br/>Usage / Quota / Stats / User / Audit"]
        SVC["Service<br/>UsageServiceImpl / QuotaServiceImpl<br/>StatsServiceImpl / UserServiceImpl"]
        SDKMOD["SDK 计价与采集<br/>AiMeteredAspect / AiUsageCollector<br/>AiBillingProperties"]
        MQ["MQ Outbox 组件<br/>MqMessageSender / MqRetryJob / MqConsumers<br/>（基础设施，当前不在计费主链路）"]
    end

    subgraph Storage["存储与中间件"]
        MYSQL[("MySQL 8<br/>ai_usage / ai_quota / ai_quota_ledger<br/>ai_usage_daily / alert_log<br/>user / operation_log / mq_outbox")]
        REDIS[("Redis 7<br/>login:token / login:role")]
        RMQ[("RabbitMQ<br/>（可选，消费者默认不启动）")]
    end

    SDK --> SDKMOD
    SDKMOD -->|"IUsageService.report（@Async aiUsageExecutor）"| SVC
    HTTP --> FILTER
    SPA -->|"Vite dev: /api 代理到 8080"| FILTER
    FILTER --> INTER --> CTRL --> SVC
    SVC --> MYSQL
    INTER --> REDIS
    MQ -.-> RMQ
    MQ -.-> MYSQL
```

请求处理要点：

- `ApiPrefixFilter`（最高优先级）把 `/api/**` 前缀剥掉再交给后续链路，因此 `/api/usage/report` 与 `/usage/report` 都能命中同一个 Controller。
- `UserInfoInterceptor` 从请求头 `token` 读取令牌，到 Redis 查 `login:token:{token}` 对应的用户 ID 与 `login:role:{userId}` 对应的角色，写入 `UserHolder` ThreadLocal，请求结束后清理；登录、注册、Swagger 路径放行。
- 所有接口返回统一 `Result`：`{ success, errorMsg, data, total, code }`。业务失败默认仍是 HTTP 200，由 `success=false` / `errorMsg` 表达，未登录为 `code=401`。

## 功能清单

以下功能均已在代码中落地：

### 用量上报与计价

- `POST /usage/report` 上报单次调用：`requestId / deptId / userId / feature / model / promptTokens / completionTokens` 必填，`cost` 可选。
- `cost` 缺省时由 `AiBillingProperties.costOf` 计算：`prompt 单价 × promptTokens / 1000 + completion 单价 × completionTokens / 1000`，保留 6 位小数并 `HALF_UP`；调用方显式传 `cost` 时以传入值为准（`@DecimalMin("0.0")` 校验非负）。
- 模型单价在 `application.yml` 的 `ai.billing` 下维护：默认价 + `models` 映射（当前配置 `gpt-4o`、`deepseek-chat`、`qwen-max`、`ollama`）；改价只改配置。
- 同一 `requestId` 重复上报返回失败提示「该请求已上报」，不新增明细、不重复累加日聚合。

### 额度治理

- 额度按 `(scope_type, scope_id, period)` 唯一管理，`scope_type` 取 `dept` / `user`，`period` 由调用方约定（如 `2026-12`、`2026-12-11`）。
- `reserve`：先查 `(requestId, reserve)` 流水，存在则幂等返回成功；额度行不存在返回「额度未初始化」；条件更新 `used + amount <= total`，`amount` 必须大于 0；影响行数为 0 返回「额度不足」；成功后写 `reserve` 流水。
- `commit`：要求存在 `reserve` 流水；已存在 `commit` 流水则幂等返回成功；否则按 `reserve` 流水金额写 `commit` 流水。`commit` 不修改 `used`（预扣时已计入）。
- `release`：要求存在 `reserve` 流水；已存在 `release` 流水则幂等返回成功；按请求携带的 `scopeType / scopeId / period` 定位额度行，条件更新 `used - amount >= 0` 退回额度，并写 `release` 流水。
- `GET /quota/list` 支持按 `scopeType`、`period` 可选过滤，按 `id` 倒序返回。

### 日聚合与统计

- 每次成功上报在同一事务内 upsert `ai_usage_daily`：`calls + 1`、`tokens + (promptTokens + completionTokens)`（先提升为 `long` 再相加）、`cost + cost`，唯一键为 `(stat_date, dept_id, feature)`。
- `GET /stats/usage?groupBy=day|dept|feature` 只读 `ai_usage_daily`，不扫描明细表；分别按 `stat_date` / `dept_id` / `feature` 分组求和 `calls / tokens / cost`，返回 `{ groupBy, data }`；其他 `groupBy` 值返回明确失败提示。

### SDK 自动采集

- `@AiMetered` 可配置 `feature`（必填）、`model`（默认空串）、`deptId` / `userId`（兜底值，为空取登录上下文）、`promptTokensField` / `completionTokensField`（默认 `promptTokens` / `completionTokens`）。
- `AiMeteredAspect` 环绕目标方法：先执行原方法，再从返回值按字段名读取 token（支持 Map key 与 POJO getter）；两个值都为 0 时按入参与返回值字符数 ÷ 1.5 向上取整粗估并记到 `completionTokens`；业务方法抛异常时仍记录（返回值按空处理）并原样抛出异常。
- `AiUsageCollector.record` 在 `@Async("aiUsageExecutor")` 线程池异步执行：核心 2 / 最大 4 / 队列 1000 / 拒绝策略 `DiscardPolicy`；每次生成 `feature:时间戳:UUID` 作为 `requestId`；缺省模型名 `unknown`、缺省科室 `unknown-dept`、缺省用户 `unknown-user`；`ai.billing.metered-enabled=false`（或环境变量 `AI_METERED_ENABLED=false`）时跳过采集；任何异常只记日志不向业务冒泡。

### 用户与鉴权

- `POST /user/login`：手机号 + 密码 + 角色登录，密码使用 BCrypt 校验（保留兼容：非 BCrypt 格式的旧哈希按 MD5 校验，成功后自动升级为 BCrypt）；成功后签发 JWT（JJWT，HS256，密钥来自 `jwt.secret`，过期时间 `jwt.expiration` 默认 86400000 ms），并把 `login:token:{token} → userId`、`login:role:{userId} → role` 写入 Redis，TTL 86400 秒；返回 `userId / name / role / hospitalId / token / 脱敏 idCard`。
- `POST /user/sign`：校验手机号格式与唯一性、身份证号格式与唯一性，BCrypt 保存密码，返回 `name / role / createTime`。
- `POST /user/loginout`：删除 Redis 中对应 token。
- `GET /user/search?name=`：按姓名模糊查询 `role=1` 的用户并脱敏身份证号（`登录/登出/搜索患者` 标注了 `@OperationLog`，由切面写入 `operation_log` 表）。
- 角色枚举保留 `1-患者 2-医院 3-医保局 4-管理员`；拦截器支持 `@Permission` 注解校验角色（管理员放行），当前计费相关 Controller 未标注该注解，即**登录即可访问**。

### 管理台（Vue 3）

- 登录 / 注册 / 首页（`/login`、`/register`、`/home`）。
- 用量上报（`/billing/usage`）：表单提交一次调用明细，展示最近一次结果。
- 额度管理（`/billing/quota`）：按范围类型与周期筛选额度列表，展示使用率进度条，支持对单行发起预扣 / 提交 / 释放。
- 用量看板（`/billing/dashboard`）：按日期 / 科室 / 功能切换维度，顶部统计卡（调用次数、总 Tokens、总成本、额度使用率），ECharts 折线（调用次数 + 成本双轴）、饼图（成本分布）、柱状图（Token 消耗），图表按需注册组件并在卸载时销毁。
- 前端 Axios 实例 `baseURL='/api'`，自动在请求头附加 `token`，收到 `code=401` 时清理登录态并跳转登录页。

### 基础设施能力

- **操作日志**：`OperationLogAspect` 环绕 `@OperationLog` 方法，记录用户 ID、操作描述、方法签名、参数（截断 500 字符）、结果摘要（截断 200 字符）与耗时；入库失败只记 WARN。
- **全局异常处理**：`BusinessException`、`@Valid` 校验失败、缺少查询参数 / 请求头、请求体无法解析、兜底异常统一转为 `Result.fail`。
- **MQ Outbox 组件**：`mq_outbox` 表 + `MqMessageSender`（写 outbox、Confirm 回调更新状态 0/1/2）+ `MqRetryJob`（每 5 分钟扫描 `status IN (0,2)` 且 `retry_count < 5` 的消息补推）+ `MqConsumers`（手动 ACK / NACK，Redisson 消息幂等，`autoStartup` 默认 `false`）+ `RabbitMQConfig`（交换机、队列、死信队列声明）。**当前用量 / 额度主链路没有发布或消费 MQ 消息**。
- **OpenAPI**：`/v3/api-docs` 与 `/swagger-ui.html`，免登录访问。
- **提示与告警数据模型**：`alert_log` 表与 `AlertLogMapper` 已建好，但尚无规则计算或告警查询接口。

## 数据模型

建表脚本：[`ai-billing/docs/ai_billing_schema.sql`](ai-billing/docs/ai_billing_schema.sql)。项目**不使用 Flyway / Liquibase**，由部署或测试时手动执行脚本建库。

### 5 张 AI 治理表

| 表 | 作用 | 关键字段 | 约束 / 索引 |
| --- | --- | --- | --- |
| `ai_usage` | AI 调用明细，每次上报一行 | `request_id`、`dept_id`、`user_id`、`feature`、`model`、`prompt_tokens`、`completion_tokens`、`cost DECIMAL(18,6)`、`created_at DATETIME(3)` | 唯一键 `uk_usage_request(request_id)`；索引 `idx_usage_dept_time(dept_id, created_at)`、`idx_usage_feature_time(feature, created_at)` |
| `ai_quota` | 按范围 + 周期的额度账户 | `scope_type`、`scope_id`、`period`、`total`、`used`、`version`（均 `DECIMAL(18,6)` / `INT`） | 唯一键 `uk_quota_scope(scope_type, scope_id, period)`；`used` 通过条件 UPDATE 修改，`version` 每次变更 +1 |
| `ai_quota_ledger` | 额度流水，每次 reserve / commit / release 一行 | `request_id`、`change_type`（reserve / commit / release / adjust）、`amount DECIMAL(18,6)`、`created_at` | 唯一键 `uk_ledger_request_type(request_id, change_type)`；索引 `idx_ledger_time(created_at)` |
| `ai_usage_daily` | 日聚合表，统计接口与看板只读它 | `stat_date`、`dept_id`、`feature`、`calls`、`tokens BIGINT`、`cost DECIMAL(18,6)` | 唯一键 `uk_daily(stat_date, dept_id, feature)` |
| `alert_log` | 告警记录（预留） | `rule_id`、`scope`、`triggered_at DATETIME(3)`、`threshold DECIMAL(18,6)` | 索引 `idx_alert_time(triggered_at)` |

### 保留的 3 张基础设施表

| 表 | 作用 | 关键约束 |
| --- | --- | --- |
| `user` | 登录账号与角色 | 主键 `id`；唯一键 `uk_id_card(id_card)`；索引 `idx_user_role(role)` |
| `operation_log` | 操作审计日志 | 索引 `idx_op_user(user_id)`、`idx_op_time(create_time)` |
| `mq_outbox` | MQ 事务消息表 | 唯一键 `uk_message_id(message_id)`；索引 `idx_status_retry(status, retry_count)` |

演示数据脚本 [`ai-billing/docs/ai_billing_demo_data.sql`](ai-billing/docs/ai_billing_demo_data.sql) 会插入一个管理员账号（手机号 `13900000000`，`role=4`）、3 条额度与 6 条日聚合记录及 3 条明细。**注意**：脚本注释写的密码是 `admin123`，但脚本内 BCrypt 哈希与该密码并不匹配，直接导入后无法用该密码登录，需自行生成 BCrypt 哈希替换或走注册接口创建账号。

> `ai-billing/docs/int.sql` 是遗留的旧库脚本，`ai_billing_schema.sql` 才是当前系统的建表脚本。

## API 接口

路径以对外暴露的 `/api` 前缀列出；由于 `ApiPrefixFilter` 会剥离前缀，不带 `/api` 的同名路径同样可用。

| 方法 | 路径 | 鉴权 | 请求 | 说明 |
| --- | --- | --- | --- | --- |
| POST | `/api/user/login` | 公开 | JSON：`phone`、`password`（6–20 位）、`role` | 登录，返回 `token` 等用户信息 |
| POST | `/api/user/sign` | 公开 | JSON：`phone`、`password`、`name`、`idCard`、`role`，可选 `hospitalPhone / hospitalPassword / insuranceType / insuranceCity` | 注册 |
| POST | `/api/user/loginout` | 需登录 | 请求头 `token` | 登出，删除 Redis 中 token |
| GET | `/api/user/search` | 需登录 | 查询参数 `name` | 按姓名模糊搜索 `role=1` 用户，身份证脱敏 |
| POST | `/api/usage/report` | 需登录 | JSON：`requestId / deptId / userId / feature / model / promptTokens / completionTokens` 必填，`cost` 可选且 ≥ 0 | 上报用量（幂等） |
| POST | `/api/quota/reserve` | 需登录 | JSON：`requestId / scopeType / scopeId / period / amount`（`amount > 0`） | 预扣额度 |
| POST | `/api/quota/commit` | 需登录 | JSON：`requestId` | 提交预扣（幂等） |
| POST | `/api/quota/release` | 需登录 | JSON：`requestId / scopeType / scopeId / period` | 释放预扣（幂等） |
| GET | `/api/quota/list` | 需登录 | 查询参数 `scopeType`（可选）、`period`（可选） | 额度列表 |
| GET | `/api/stats/usage` | 需登录 | 查询参数 `groupBy` 必填，`day` / `dept` / `feature` | 用量统计（读日聚合表） |
| GET | `/api/audit/ping` | 需登录 | — | 审计模块健康检查，返回 `audit module ready` |
| GET | `/v3/api-docs`、`/swagger-ui.html`（带 `/api` 前缀同样可用） | 公开 | — | OpenAPI 文档与 Swagger UI；拦截器放行 `/v3/api-docs/**`、`/swagger-ui/**`、`/swagger-ui.html`、`/webjars/**` |

鉴权方式：除登录、注册与 Swagger 外，请求头必须带 `token`；后端用该 token 到 Redis 查 `login:token:{token}`，缺失或过期返回 `{ "success": false, "code": 401, "errorMsg": "请先登录" | "登录已过期，请重新登录" }`。

## 快速开始

### 前置条件

- JDK 21（`pom.xml` 指定 `java.version=21`，Maven Wrapper 在 `ai-billing/` 下）
- Node.js 20+ 与 npm（CI 使用 Node 20；构建命令为 `vue-tsc && vite build`）
- MySQL 8.0+ 与 Redis 7（后端启动时 Redisson 会连接 Redis；数据库需先导入建表脚本）
- RabbitMQ 可选：当前计费主链路不经过 MQ，测试配置与消费者默认配置均不启动消费者

### 1. 准备中间件与数据库

如果本机没有可复用的 MySQL / Redis 容器，可用 Docker 启动一套（端口被占用时请调整 `application.yml` 对应环境变量）：

```powershell
docker run -d --name ai-billing-mysql -p 3306:3306 -e MYSQL_ROOT_PASSWORD=123456 mysql:8.0
docker run -d --name ai-billing-redis -p 6379:6379 redis:7 redis-server --requirepass 123456
```

在仓库根目录导入建表脚本：

```powershell
docker exec ai-billing-mysql mysql -uroot -p123456 -e "CREATE DATABASE IF NOT EXISTS ai_billing DEFAULT CHARACTER SET utf8mb4;"
docker cp ai-billing/docs/ai_billing_schema.sql ai-billing-mysql:/tmp/schema.sql
docker exec ai-billing-mysql sh -c "mysql -uroot -p123456 --default-character-set=utf8mb4 ai_billing < /tmp/schema.sql"
```

可选：导入演示数据（见上文关于演示密码的说明）：

```powershell
docker cp ai-billing/docs/ai_billing_demo_data.sql ai-billing-mysql:/tmp/demo.sql
docker exec ai-billing-mysql sh -c "mysql -uroot -p123456 --default-character-set=utf8mb4 ai_billing < /tmp/demo.sql"
```

### 2. 环境变量

`application.yml` 内置本地开发默认值（`localhost:3306/ai_billing`、`root/123456`、Redis `localhost:6379` 无密码），生产必须覆盖。变量清单见 [`.env.example`](.env.example)：

| 变量 | 默认值（`application.yml`） | 说明 |
| --- | --- | --- |
| `DB_URL` | `jdbc:mysql://localhost:3306/ai_billing?...` | 数据源 URL |
| `DB_USERNAME` | `root` | 数据库用户 |
| `DB_PASSWORD` | `123456` | 数据库密码 |
| `REDIS_HOST` / `REDIS_PORT` / `REDIS_DATABASE` | `localhost` / `6379` / `0` | Redis 连接 |
| `REDIS_PASSWORD` | 空 | Redis 密码（Redis 启用 `requirepass` 时必填） |
| `RABBITMQ_HOST` / `RABBITMQ_PORT` / `RABBITMQ_USERNAME` / `RABBITMQ_PASSWORD` | `localhost` / `5672` / `guest` / `guest` | RabbitMQ 连接 |
| `JWT_SECRET` | 开发用默认串 | JWT 签名密钥（HS256 要求至少 32 字节，生产必须替换） |
| `JWT_EXPIRATION` | `86400000` | JWT 过期毫秒数 |
| `AI_METERED_ENABLED` | `true` | `@AiMetered` 采集总开关 |

`.env` 文件不会被 Spring Boot 自动加载，请在启动进程的环境变量里设置（可用 Spring Boot 的 `--spring.config.import=optional:file:.env[.properties]` 或 IDE 运行配置）。

### 3. 启动后端

```powershell
cd ai-billing
$env:JAVA_HOME = 'F:\jdk21'      # 改为本机 JDK 21 路径
$env:REDIS_PASSWORD = '123456'   # 若 Redis 未设密码则留空
$env:DB_PASSWORD = '123456'
.\mvnw.cmd spring-boot:run
```

服务监听 `http://localhost:8080`，Swagger UI：`http://localhost:8080/swagger-ui.html`。

也可以先打包再运行：

```powershell
cd ai-billing
.\mvnw.cmd -DskipTests package
java -jar target\ai-billing-1.0.0.jar
```

### 4. 启动或构建前端

```powershell
cd frontend
npm ci            # 或 npm install
npm run dev       # http://localhost:3000，/api 代理到 http://localhost:8080 并去掉 /api 前缀
npm run build     # 产物输出到 frontend/dist
```

### 5. 验证接口

```bash
# 1) 注册（公开）
curl -X POST http://localhost:8080/api/user/sign \
  -H "Content-Type: application/json" \
  -d '{"phone":"13800001111","password":"123456","name":"测试用户","idCard":"110101199001011234","role":4}'

# 2) 登录拿 token（公开）
curl -X POST http://localhost:8080/api/user/login \
  -H "Content-Type: application/json" \
  -d '{"phone":"13800001111","password":"123456","role":4}'

# 3) 上报用量（不传 cost，由服务端按 gpt-4o 单价计费）
curl -X POST http://localhost:8080/api/usage/report \
  -H "Content-Type: application/json" -H "token: <登录返回的 token>" \
  -d '{"requestId":"demo-001","deptId":"dept-1001","userId":"user-2001","feature":"tcm-qc","model":"gpt-4o","promptTokens":1000,"completionTokens":500}'

# 4) 查询统计
curl "http://localhost:8080/api/stats/usage?groupBy=dept" -H "token: <token>"
```

### 关于 Docker Compose

仓库内的 `docker-compose.yml` 与 `docker-compose.standalone.yml` **当前不是可用的启动路径**，请勿直接使用：

- `docker-compose.yml` 的构建上下文写的是 `./insurance`（目录不存在），镜像构建会失败；
- `ai-billing/Dockerfile` 使用 `eclipse-temurin:17` 构建与运行，而 `pom.xml` 指定 Java 21；
- `docker-compose.standalone.yml` 将旧脚本 `ai-billing/docs/int.sql` 挂载为 MySQL 初始化脚本，而非 `ai_billing_schema.sql`。

在上面这些问题修复前，请使用前文本机 / Docker 手动方式启动。CI 配置（`.github/workflows/ci.yml`）同样直接用 `docker run mysql:8.0` 与 `redis:7 --requirepass 123456` 准备中间件。

## 测试

### 两类测试

| 类别 | 测试类（用例数） | 依赖 |
| --- | --- | --- |
| 纯单测 / MockMvc 切片（15 个类，**152** 例） | `ApiPrefixFilterTest`(6)、`UserInfoInterceptorTest`(19)、`UserControllerTest`(10)、`UsageControllerTest`(10)、`QuotaControllerTest`(10)、`StatsControllerTest`(5)、`AuditControllerTest`(1)、`AiBillingPropertiesPricingTest`(13)、`AiMeteredAspectTest`(5)、`AiMeteredAspectBranchTest`(7)、`AiUsageCollectorTest`(8)、`QuotaServiceImplTest`(20)、`UsageServiceImplTest`(8)、`StatsServiceImplTest`(7)、`UserServiceImplTest`(23) | 仅 JUnit 5 / Mockito / MockMvc standalone，不需要 MySQL / Redis |
| 集成测试（4 个类，各 1 例） | `UsageReportIdempotencyTest`（同一 requestId 两次 = 1 行明细、成本只加一次）、`UsageDailyReconciliationTest`（20 条明细求和 = 日聚合，误差 0）、`QuotaConcurrencyTest`（100 并发抢 total=10 → 恰好 10 成功、used=10、流水 10 行）、`AiBillingPropertiesBindingTest`（yml 单价真实绑定到 Map，`gpt-4o` 1000+500 token = `0.052500`） | 需先启动 MySQL 与 Redis |

集成测试使用 `src/test/resources/application-test.yml`：连接 `localhost:3306/ai_billing`（`root/123456`，需先导入 `ai_billing_schema.sql`）与 `localhost:6379`（密码 `123456`），并关闭 RabbitMQ 消费者与动态声明。测试用唯一 `scopeId` / `deptId` 隔离数据并在 `@AfterEach` 清理。

### 只跑不依赖中间件的 152 个用例

在 `ai-billing` 子目录执行（`-o` 为离线模式，本机已缓存依赖时可用）：

```powershell
cd ai-billing
$env:JAVA_HOME = 'F:\jdk21'
.\mvnw.cmd -o test "-Dtest=!UsageReportIdempotencyTest,!UsageDailyReconciliationTest,!QuotaConcurrencyTest,!AiBillingPropertiesBindingTest"
```

本机实测结果：

```text
Tests run: 152, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
```

### 跑全量测试（含 4 个集成测试）

前置：MySQL（`localhost:3306`，库 `ai_billing` 已导入建表脚本，`root/123456`）与 Redis（`localhost:6379`，密码 `123456`）已就绪。CI 按同样参数启动容器后执行：

```powershell
cd ai-billing
$env:JAVA_HOME = 'F:\jdk21'
.\mvnw.cmd test
```

> 4 个集成测试依赖共享的本机容器与固定账号密码，本地未启动中间件时会因连接失败而报错；CI（`.github/workflows/ci.yml`）在 `push main` / `pull_request` 时启动 MySQL 与 Redis 并运行 `./mvnw -B test`，前端 job 执行 `npm ci && npm run build`。

## 设计取舍与已知限制

### 设计取舍

- **幂等靠唯一索引兜底，不靠先查后写**：用量明细直接 `INSERT` 并捕获 `DuplicateKeyException`；日聚合用 `ON DUPLICATE KEY UPDATE` 原子累加，避免并发下「查完再写」的窗口。
- **额度用条件 UPDATE**：`used + amount <= total` 与 `used - amount >= 0` 把并发判断交给 InnoDB 行锁，影响行数是唯一成功标准；`version` 字段每次更新 +1，暂未在 SQL 中做 CAS 比较。
- **金额统一 `DECIMAL(18,6)` + `BigDecimal`**：计算、落库、求和均不使用浮点。
- **看板只读聚合表**：明细表只增不扫，统计查询按 `stat_date / dept_id / feature` 分组聚合 `ai_usage_daily`。
- **计量是旁路**：SDK 采集异步执行、线程池满直接丢弃、异常全部吞掉并记日志，保证不影响业务主流程。

### 已知限制（如实说明）

- **没有独立的租户隔离**：`deptId`、`userId`、额度的 `scopeType/scopeId` 均由调用方在请求体中传入，服务端不校验调用者是否有权上报该科室 / 用户，也不按租户过滤统计与额度列表。
- **鉴权只靠拦截器 + Redis**：`UserInfoInterceptor` 用请求头 `token` 到 Redis 校验，不校验 JWT 签名；`@Permission` 注解与拦截器逻辑存在，但当前所有 Controller 均未标注，登录后即可访问全部接口；`UserHolder` 中的用户上下文也未与计费上报、额度操作绑定。登出只删除 token 键，不删除 `login:role:{userId}`。
- **`release` 未校验额度归属与 reserve 的关联**：`ai_quota_ledger` 没有 `quota_id` 或 scope 字段，只记录 `(request_id, change_type, amount)`；`release` 由调用方传入 `scopeType/scopeId/period` 定位额度行，只校验存在 `reserve` 流水和 `used - amount >= 0`，不校验该行是否就是当初 `reserve` 的那一行。`commit` 与 `release` 也不互斥（同一 `requestId` 可以先 `commit` 再 `release`）。
- **并发重复 `commit` / `release` 会撞唯一键回滚**：顺序重复调用由 `ledgerExists` 预检查返回幂等成功；但两个并发请求同时通过预检查时，后写入者触发 `uk_ledger_request_type` 冲突，`writeLedger` 捕获后重新抛出 `DuplicateKeyException` 使事务回滚，接口表现为异常而非幂等成功。`reserve` 的并发重复同理（条件 UPDATE 已执行，随后流水插入失败触发整体回滚，不会多扣）。
- **调用方仍可自报金额**：`/usage/report` 显式传入 `cost` 时以传入值为准（兼容手动上报）；SDK 内部也是先按配置算出 `cost` 再写入请求体，因此直接调接口的非受信调用方可以绕开服务端计价。
- **SDK 粗估不精确**：返回值里没有 token 字段时按字符数 ÷ 1.5 粗估且全部记入 `completionTokens`；切面每次调用生成新的 `requestId`，重试或重复调用不会自动去重；`aiUsageExecutor` 队列满时直接丢弃计量数据。
- **日聚合维度有限**：`ai_usage_daily` 只按 `(stat_date, dept_id, feature)` 聚合，没有用户、模型维度；日期取 JVM 的 `LocalDate.now()`，依赖服务器时区；统计接口没有日期区间或租户过滤参数，始终返回全量分组结果。
- **`alert_log` 仅建表**：没有告警规则计算、阈值触发或查询接口。
- **MQ Outbox 未接入计费主链路**：`mq_outbox`、发送器、补推任务与消费者框架均在，但没有业务代码调用发送或依赖消费；消费者默认不启动，`MqMessageSender` 中仍有非计费业务的发送方法签名。
- **建表方式为手动 SQL**：未引入 Flyway 等迁移工具，结构变更需要手动维护 `ai_billing_schema.sql` 与线上库；`docs/int.sql` 为遗留脚本，与当前表结构不一致。
- **演示数据密码不可用**：`ai_billing_demo_data.sql` 中管理员哈希与注释所称的 `admin123` 不匹配。
- **Docker / Compose 不可直接使用**：见上文「关于 Docker Compose」；`Dockerfile` 基础镜像为 JDK 17，与 Java 21 要求不符。
- **后端内嵌静态页陈旧**：`ai-billing/src/main/resources/static/` 里仍是旧前端构建产物（`index.html` 标题为「医保核销系统」），与 `frontend/` 当前源码不同步；开发请用 `npm run dev`，后端同源部署需自行把 `frontend/dist` 同步到 `static` 或由网关托管。
- **集成测试依赖共享容器**：`application-test.yml` 写死 `localhost:3306` / `localhost:6379` 及 `123456` 密码，需要本机已有同参数 MySQL、Redis 并预先建表；未启动中间件时这 4 个类会失败。
- **CORS 仅限本地**：`MvcConfig` 只允许 `http://localhost:*` 与 `http://127.0.0.1:*`，生产部署需自行补充域名或走同源反向代理。
- **`user` 表字段与角色保留旧业务语义**：如 `insurance_type`、`personal_account_balance` 等字段仍在表结构与注册逻辑中，但与计费治理无关；新系统的角色未做细分。

## 项目结构

```text
ai-billing/
├── ai-billing/                          # Spring Boot 后端（Maven Wrapper 在此目录）
│   ├── pom.xml
│   ├── mvnw / mvnw.cmd
│   ├── Dockerfile                       # 多阶段构建（基础镜像 JDK 17，见已知限制）
│   ├── docs/
│   │   ├── ai_billing_schema.sql        # 5 张治理表 + 3 张基础设施表
│   │   ├── ai_billing_demo_data.sql     # 演示数据
│   │   └── int.sql                      # 遗留旧库脚本（当前流程不使用）
│   └── src/
│       ├── main/java/com/xxj/aibilling/
│       │   ├── AiBillingApplication.java
│       │   ├── common/                  # Result、异常、JWT、拦截器、ApiPrefixFilter、AOP 日志、MQ Outbox、配置
│       │   ├── controller/              # User / Usage / Quota / Stats / Audit
│       │   ├── domain/                  # dto / po / vo
│       │   ├── mapper/                  # MyBatis-Plus Mapper（含条件 UPDATE 与 upsert SQL）
│       │   ├── sdk/                     # @AiMetered、切面、采集器、计价配置
│       │   └── service/                 # 接口 + impl
│       ├── main/resources/
│       │   ├── application.yml
│       │   └── static/                  # 旧前端构建产物（未同步）
│       └── test/
│           ├── java/com/xxj/aibilling/  # 15 个单测/切片类 + 4 个集成测试类
│           └── resources/application-test.yml
├── frontend/                            # Vue 3 + Vite + Element Plus + ECharts
│   ├── package.json
│   ├── vite.config.ts                   # 端口 3000，/api 代理到 8080
│   └── src/
│       ├── api/index.ts                 # 接口路径常量
│       ├── utils/request.ts             # Axios 实例、token 注入、统一响应处理
│       ├── router/index.ts              # /login /register /home /billing/*
│       └── views/billing/               # Usage.vue / Quota.vue / Dashboard.vue
├── docs/SDK.md                          # SDK 三种接入方式说明
├── .env.example                         # 环境变量示例
├── docker-compose.yml                   # 复用宿主机中间件（构建上下文失效，见已知限制）
├── docker-compose.standalone.yml        # 自带 MySQL/Redis/RabbitMQ（挂载旧脚本）
├── .github/workflows/ci.yml             # 后端测试（MySQL + Redis）+ 前端构建
├── LICENSE                              # MIT
└── README.md
```

## License

[MIT](LICENSE) © 2026 xxinjie21
