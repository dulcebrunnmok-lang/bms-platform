# 工程与编码规范

> 版本：v1.0　适用：所有由人工或 AI（Trae）编写的代码

## 1. 仓库与版本
| 项目 | 规定 |
|---|---|
| 仓库结构 | 见 architecture.md 8.1（Monorepo） |
| Java | JDK 21，Gradle（Kotlin DSL），多项目构建；根目录统一管理依赖版本（version catalog：`gradle/libs.versions.toml`） |
| 基础包名 | `com.bms`（可在项目初始化时统一替换） |
| Python | 3.12，依赖管理使用 uv，代码检查使用 ruff，类型检查使用 mypy |
| 前端 | Node 20 LTS，pnpm，ESLint + Prettier |
| 组件版本 | Spring Boot 3.3.x、PostgreSQL 16、Redis 7.2、TDengine 3.3.x、EMQX 5.x、MinIO 最新稳定版 |

## 2. 后端模块结构（platform-server）
```
com.bms.platform
├── shared/                  # 公共：异常、分页、多租户上下文、ID、时间工具（不包含业务）
├── iam/
├── asset/
│   ├── api/                 # 对其他模块公开：接口、DTO、领域事件 —— 唯一允许被其他模块引用的包
│   ├── web/                 # Controller，只做参数转换和权限注解
│   ├── app/                 # 应用服务：事务边界、编排
│   ├── domain/              # 实体、值对象、领域规则（不依赖 Spring 和 MyBatis）
│   └── infra/               # Mapper、外部系统访问、Redis/TDengine 访问的实现
├── realtime/  control/  alarm/  energy/  schedule/  graphic/  report/  ops/
└── timeseries/              # TimeSeriesRepository 接口（api 包）及 TDengine 实现（infra 包）
```
模块名对应关系：iam=M01、asset=M02、realtime=M05、control=M06、alarm=M07、energy=M08、schedule=M09、graphic=M10、report=M11、ops=M12。

### 2.1 依赖规则（ArchUnit 强制检查，CI 不通过不得合并）
1. 模块 A 只能引用模块 B 的 `api` 包。
2. `domain` 包不得依赖 `infra`、`web`、Spring Web 和 MyBatis。
3. `web` 包不得直接调用 `infra` 包。
4. 只有 `timeseries.infra` 可以引用 TDengine 驱动。
5. 只有 `control` 模块可以发布 MQTT 指令主题。
6. 模块依赖方向必须与 architecture.md 3.2 一致，禁止循环依赖。

## 3. 编码规则
### 3.1 通用
- 实体与 DTO 分离：Controller 的入参和出参只使用 DTO，禁止直接返回数据库实体。
- 对象转换使用 MapStruct。
- 所有对外接口在 Controller 上声明权限注解：`@PreAuthorize("hasAuthority('ast:point:write')")`。
- 业务校验失败时抛出 `BizException(错误码, 参数)`，由全局异常处理器统一转换为 Problem Details。
- 禁止吞掉异常；禁止使用 `System.out` 和 `printStackTrace`。
- 时间类型一律使用 `Instant`（UTC）；需要按项目时区计算时，显式传入 `ZoneId`，**禁止使用服务器默认时区**。
- 金额和能耗用量使用 `BigDecimal`；实时值和时序值使用 `double`。

### 3.2 数据访问
- 所有业务表的查询自动附加 `project_id` 条件（MyBatis-Plus 多租户插件）；需要跨项目查询的场景（如系统级任务）必须显式标注并说明理由。
- 表结构变更一律通过 Flyway 迁移脚本：`V{yyyyMMddHHmm}__{描述}.sql`；已发布的迁移脚本禁止修改。
- 批量写入使用批处理，单批不超过 1000 行。
- TDengine 访问只能通过 `TimeSeriesRepository`；写入使用参数绑定或无模式写入（schemaless），禁止拼接字符串。

### 3.3 事件
- 模块间的异步通知使用 Spring Modulith 的应用事件（进程内）；跨进程使用 Redis Stream。
- 事件命名为过去式：`PointConfigChanged`、`AlarmRaised`、`CommandCompleted`。
- 事件消费者必须幂等。

### 3.4 日志
- 使用 SLF4J，输出 JSON 格式，每条日志携带 `traceId`、`projectId`、`userId`。
- 日志级别：正常业务流程 INFO；可恢复的异常 WARN；需要人工介入的问题 ERROR。
- **禁止在日志中输出**：密码、Token、证书私钥和完整的个人信息。
- 高频链路（数据接入、实时推送）禁止逐条输出 INFO 日志，改用指标统计。

### 3.5 指标（Prometheus，Micrometer）
必须提供的指标：
- 接入：`ingest_points_total`、`ingest_batch_latency_seconds`、`ingest_dropped_total{reason}`
- 推送：`ws_sessions`、`ws_push_latency_seconds`、`ws_subscribed_points`
- 控制：`control_commands_total{status}`、`control_latency_seconds`
- 能耗：`energy_job_duration_seconds`、`energy_missing_hours_total`

## 4. 测试
| 类型 | 工具 | 要求 |
|---|---|---|
| 单元测试 | JUnit 5 + AssertJ + Mockito | domain 和 app 层核心逻辑覆盖率 ≥ 80% |
| 集成测试 | Testcontainers（PostgreSQL、Redis、TDengine、EMQX） | 每个模块的主要流程至少一条 |
| 架构测试 | ArchUnit + Spring Modulith 验证 | 每次构建执行 |
| 契约测试 | 根据 OpenAPI 校验 Controller 的实际出入参 | 接口变更时必须通过 |
| 前端 | Vitest；关键流程使用 Playwright | |
| 端到端 | 模拟器 → 网关 → 平台 → 页面 | 一期里程碑验收时执行 |

测试命名：`方法名_场景_期望结果`，如 `create_whenPointNotWritable_shouldReject`。

**必须测试的规则**：domain-model.md 第 13 节的全部领域不变量、control-safety.md 第 10 节、energy-calculation.md 第 12 节。

## 5. 前端结构
```
web/src
├── api/            # 由 openapi-typescript 自动生成的类型 + 请求封装（禁止手写接口类型）
├── realtime/       # STOMP 客户端、订阅管理（按视图订阅与取消）
├── stores/         # Pinia
├── modules/        # 按业务划分：monitor、graphic、energy、alarm、asset、system
├── components/     # 通用组件
├── graphic-engine/ # 组态引擎（独立目录，与业务代码解耦）
└── styles/
```
- 实时值统一通过 `realtime` 层获取，业务组件不得直接操作 WebSocket。
- 显示实时值的组件必须处理三种状态：正常、质量异常（显示质量提示）、通讯中断（灰色）。
- 所有控制操作必须通过统一的“控制确认”组件，禁止在业务组件中直接调用控制接口。

## 6. Git 与提交
- 分支：`main`（受保护）；功能分支 `feat/T{任务编号}-{简述}`；修复分支 `fix/...`。
- 提交信息遵循 Conventional Commits：`feat(asset): 支持按语义选择器查询点位`。
- 每个任务一个分支、一个合并请求；合并请求描述中注明任务编号和验收结果。
- 合并条件：CI 全部通过（编译、测试、ArchUnit、契约校验）并经过人工审核。

## 7. 安全
- 配置中的敏感信息（数据库密码、JWT 密钥）通过环境变量注入，禁止提交到仓库。
- 所有 SQL 使用参数绑定。
- 文件上传：校验类型和大小（默认最大 50 MB），存储时重命名，禁止使用原始文件名作为存储路径。
- 依赖漏洞扫描纳入 CI。
