# AGENTS.md：在本仓库使用 Trae 协作

> 本文件面向所有 AI 编码代理（Trae / Claude / Codex 等）与新加入的开发者。
> 目标：任何人打开仓库，按本文件即可安全地修改、验证、交付，不需要口头交接。

## 0. 开工前先读

| 顺序 | 文件 | 用途 |
| --- | --- | --- |
| 1 | [docs/architecture.md](docs/architecture.md) | 模块划分、技术选型、部署拓扑 |
| 2 | [docs/domain-model.md](docs/domain-model.md) | 领域模型、数据表、领域不变量 |
| 3 | [docs/dev-conventions.md](docs/dev-conventions.md) | 分层、编码、测试、Git 规范 |
| 4 | [.trae/rules/project_rules.md](.trae/rules/project_rules.md) | 强制规则（架构不变量） |
| 5 | [.trae/rules/web_standards.md](.trae/rules/web_standards.md) | 前端页面与交互标准 |
| 6 | [docs/ai-collaboration.md](docs/ai-collaboration.md) | 上手流程、任务模板、当前状态、常见坑 |

按领域再加读：`api-design.md`（接口）、`mqtt-protocol.md`（网关报文）、`control-safety.md`（写点）、`energy-calculation.md`（能耗口径）。

## 1. 项目速览

技术栈：JDK 21 + Spring Boot 3.3（Gradle Kotlin DSL）、PostgreSQL 16、Redis 7、TDengine 3.3、EMQX 5、Python 3.12（analytics-service）、Vue 3 + Vite + Element Plus + Pinia。

| 目录 | 职责 |
| --- | --- |
| `contracts/` | OpenAPI 与 MQTT JSON Schema，**接口的唯一事实来源** |
| `platform-server/` | 平台主服务（iam/asset/realtime/control/alarm/energy/schedule/graphic/report/ops） |
| `ingest-service/` | MQTT 消费、校验、写 TDengine、推 Redis、发布变化事件 |
| `analytics-service/` | Python：AI 能耗异常检测 |
| `edge-gateway/` | 网关：驱动、上报、断线缓存补传 |
| `simulators/` | BACnet/IP 与 Modbus TCP 设备模拟器 |
| `shared-lib/`、`timeseries-lib/` | 公共基础与时序访问库 |
| `web/` | 前端（Vue 3），26 个页面 |
| `deploy/` | Docker Compose、Nginx、初始化脚本 |
| `docs/` | 架构、领域、协议、任务卡 |

本地入口：<http://localhost:8088>。登录账号由部署方单独提供（本地演示环境的初始化凭据只存在于 `deploy/compose/.env.local` 等未跟踪的本地配置中，**禁止写入任何被版本管理的文件**）。

## 2. 常用命令

### 一键起服务（Windows 用 C:\bmsrepo，见第 3 节）

```powershell
docker compose --env-file deploy/compose/.env.local -f deploy/compose/docker-compose.local.yml up -d --wait --wait-timeout 240
```

### 前端

```powershell
cd web
npm install          # 首次
npm run build        # vue-tsc 类型检查 + vite 构建
npm run test         # vitest，基线：26 个文件 / 173 项全绿
npx prettier --write <改动的文件>
```

改前端后必须重建镜像并重启，页面才会更新：

```powershell
$env:DOCKER_BUILDKIT='0'
docker build -f web/Dockerfile -t bms/web:1.0.0 .
docker compose --env-file deploy/compose/.env.local -f deploy/compose/docker-compose.local.yml up -d --wait --wait-timeout 240
```

### 后端

```powershell
./gradlew build            # 编译 + 单测 + ArchUnit 架构检查
./gradlew :platform-server:test
```

### 数据分析服务

```powershell
cd analytics-service
uv sync
uv run pytest
uv run ruff check .
uv run mypy .
```

### 排障

```powershell
docker compose -f deploy/compose/docker-compose.local.yml ps
docker compose -f deploy/compose/docker-compose.local.yml logs -f platform
```

## 3. Windows 环境注意事项

- 仓库真实路径 `F:\AI代码仓库`；`C:\bmsrepo` 是指向它的 Junction。Docker 相关命令在 `C:\bmsrepo` 下执行，避免路径大小写问题。
- PowerShell 5 不支持 `&&`、`||`、三元运算：用分号串联并判断 `$LASTEXITCODE`。
- 构建前端镜像前设置 `$env:DOCKER_BUILDKIT='0'`（本机 BuildKit 会失败）。
- 依赖 Docker Desktop（含 WSL2）运行 PostgreSQL / TDengine / EMQX / Redis。
- 时区固定 `Asia/Shanghai`；数据时间以 `Instant` 存储，展示按项目时区换算。

## 4. 硬性规则（违反即返工）

1. **契约优先**：新增/修改接口先改 `contracts/`，再改代码；不得实现契约外接口。
2. **模块边界**：模块间只能引用对方的 `api` 包；不得注入其他模块的 Mapper / Service 实现 / 实体。
3. **迁移脚本只增不改**：`V{yyyyMMddHHmm}__{描述}.sql`，已发布脚本禁止修改。
4. **时序数据只走 `TimeSeriesRepository`**，不写 PostgreSQL。
5. **写点只走 control 模块 api**，其他模块不得发布 MQTT 指令。
6. **多租户**：业务表带 `project_id`，跨实体引用必须校验同项目。
7. **时间**：`Instant` 存储，按项目时区显式传 `ZoneId`，禁止依赖服务器默认时区。
8. **敏感信息**：密码、Token、证书只走环境变量或本地未跟踪配置，不写入代码、文档、提交信息。
9. **不改测试期望来通过测试**（除非任务明确要求）；不删除、不跳过已有测试。
10. **不做未被要求的架构改动**：一次只做一件事，范围外的问题写进总结。

## 5. 前端改动速查

- 页面骨架统一使用 `page / page-head / page-title / page-subtitle / panel / panel-head / panel-body / filter-bar / stat-grid / stat-card / empty / hint`（定义在 `web/src/styles/main.css`）。
- 列表页标准：统计卡 + 筛选栏（含“清空筛选”）+ 分页 + 空态 + 错误 `el-alert` + 导出（有业务价值时）。
- 交互：确认框一律 `ElMessageBox`，提示一律 `ElMessage`；**禁止 `window.confirm/alert/prompt`**。
- 接口：只用 `web/src/api/*` 封装 + `api/generated` 类型，禁止手写契约类型；请求头与项目上下文由 `apiRequest` 统一处理。
- 权限：`auth.hasPermission('域:资源:动作')`；路由 `meta.permission` 与后端 `@PreAuthorize` 必须一致。
- 项目切换：页面必须 `watch(() => auth.activeProjectId)` 重新加载并清空旧数据。
- 实时值：只通过 `realtime` store 获取；必须处理正常 / 质量异常 / 通讯中断三种状态。
- 质量标识：能耗数据一律带 `QualityTag`，`INCOMPLETE` 必须显著提示。
- 详细清单见 `.trae/rules/web_standards.md`。

## 6. 后端改动速查

- 分层：`web`（Controller，仅参数转换 + 权限注解）→ `app`（事务与编排）→ `domain`（实体/规则，不依赖 Spring、MyBatis）→ `infra`（Mapper、外部访问）。
- Controller 入参/出参只用 DTO，实体不直接暴露；转换用 MapStruct。
- 业务异常 `BizException(错误码, 参数)`，由全局处理器统一转 Problem Details。
- 写操作必须记录审计（AOP），权限码新增要同步 Flyway 权限种子与前端菜单。
- 测试命名：`方法名_场景_期望结果`；领域不变量、控制安全、能耗口径必须覆盖文档用例。

## 7. 完成定义（Definition of Done）

前端改动：

1. `npm run build` 通过；
2. `npm run test` 26 文件 / 173 项全绿（新增测试可增加数量，不得减少）；
3. 重建镜像 + compose 全部 Healthy；
4. 浏览器核验页面（登录 → 目标页面 → 关键交互），必要时截图或记录证据；
5. 中文 Conventional Commit 提交。

后端改动：

1. `./gradlew build` 通过（含 ArchUnit）；
2. 契约校验通过（改过 `contracts/` 时）；
3. 涉及 Flyway 时验证升级脚本可在空库重放；
4. 中文 Conventional Commit 提交。

## 8. 提交规范

- 格式：`feat(web): 中文摘要` / `fix(asset): 中文摘要`，模块范围取目录名。
- 一次提交只做一类改动；不混入格式化噪音。
- 不主动 `push`、不 `force push`、不跳过 hooks；需要推送时由人工确认。

## 9. 当前状态（2026-12）

- 前端 26 个页面已全部完成商业化重构（统计卡、筛选、空态、错误提示、权限控制、导出、分页）。
- 后端一期模块（iam / asset / realtime / control / alarm / energy / schedule / graphic / report / ops）已实现并通过构建。
- 已知限制：演示环境的部分点位近 30 天无历史数据（TDengine 为空时曲线与统计显示“—”，属数据侧为空）；演示凭据只用于本地。
- 模块级细节与常见坑见 [docs/ai-collaboration.md](docs/ai-collaboration.md)。

## 10. 卡住时怎么做

- 文档未覆盖、文档互相矛盾、需要架构级取舍：**停下来提问**，列出 2~3 个可选方案与影响，不要自行假设。
- 需要新增依赖/中间件：先说明理由并征求确认。
- 工具或环境失败：附上命令、错误原文、已尝试的方案，再请求协助。
