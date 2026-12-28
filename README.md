# BMS Platform：楼控 + 能耗 + 可视化综合平台

## 快速开始

> 整目录复制到新电脑、想一句话让 Trae 跑起来：直接看 [START-HERE.md](START-HERE.md)，
> 执行 `powershell -ExecutionPolicy Bypass -File deploy/scripts/dev-up.ps1` 即可。

### 首次准备（新电脑 / 新环境）

```powershell
git clone https://github.com/dulcebrunnmok-lang/bms-platform.git
cd bms-platform
```

依赖：Docker Desktop（含 WSL2）、Git、Node.js 20+；改后端需要 JDK 21（用 `./gradlew` 自带 wrapper），改 AI 服务需要 Python 3.11+ 与 `uv`。
建议把仓库放在**纯英文路径**下（如 `D:\code\bms-platform`），避免个别工具对中文路径处理不一致。

配置有两种方式，二选一：

| 方式 | 命令 | 说明 |
| --- | --- | --- |
| 一键脚本（推荐） | `bash deploy/scripts/init-deploy.sh --edition lite` | 自动生成随机密码的 `.env`、初始化 TDengine、启动全部服务并创建首个项目与管理员；管理员密码见生成的 `deploy/compose/.env`。Windows 请在 Git Bash 或 WSL 中执行 |
| 复用现有配置 | 复制 `deploy/compose/.env.example` 为 `deploy/compose/.env.local`，填好密码后再启动 | 适合已经拿到团队环境配置文件的情况 |

已有配置时启动：

```powershell
docker compose --env-file deploy/compose/.env.local -f deploy/compose/docker-compose.local.yml up -d --wait --wait-timeout 240
```

数据库全新、还没有账号时，补跑一次初始化（幂等，可重复执行）：

```bash
bash deploy/scripts/init-data.sh --edition local --env-file deploy/compose/.env.local
```

前端本地开发（可选）：

```powershell
cd web
npm install
npm run dev
```

访问 <http://localhost:8088>，使用部署方提供的本地管理员账号登录（凭据只放在本地未跟踪配置中，不要写入仓库）。

| 校验项 | 命令 |
| --- | --- |
| 前端类型检查与构建 | `cd web; npm run build` |
| 前端单元测试（基线 26 文件 / 173 项） | `cd web; npm run test` |
| 后端构建（含 ArchUnit） | `./gradlew build` |
| 服务状态 | `docker compose -f deploy/compose/docker-compose.local.yml ps` |

## 用 Trae 协作

本仓库已配置为「任何人 + 任何 AI 会话都能直接接手」的模式：

| 入口 | 说明 |
| --- | --- |
| [AGENTS.md](AGENTS.md) | AI/开发者的统一入口：命令、规则、完成定义、当前状态 |
| [docs/ai-collaboration.md](docs/ai-collaboration.md) | 上手流程、任务描述模板、模块状态、常见坑、交接检查单 |
| [.trae/rules/project_rules.md](.trae/rules/project_rules.md) | 强制架构规则与交付验证要求 |
| [.trae/rules/web_standards.md](.trae/rules/web_standards.md) | 前端页面骨架、列表页清单、交互与权限规范 |

把任务交给 Trae 时，按「目标 / 范围 / 口径 / 验收 / 约束」五段式描述即可，示例见协作指南第 4 节。

## 文档

| 文档 | 说明 |
| --- | --- |
| [architecture.md](docs/architecture.md) | 平台总体架构，含模块划分、技术选型与部署拓扑 |
| [domain-model.md](docs/domain-model.md) | 领域模型与数据设计，含设备树、点位与时序数据表结构 |
| [mqtt-protocol.md](docs/mqtt-protocol.md) | 网关与平台之间的 MQTT 主题、报文结构与断网补传规则 |
| [api-design.md](docs/api-design.md) | REST 与 WebSocket 接口规范 |
| [control-safety.md](docs/control-safety.md) | 控制安全设计，含互锁、权限与失败保护 |
| [energy-calculation.md](docs/energy-calculation.md) | 能耗计算规则与分项计量口径 |
| [dev-conventions.md](docs/dev-conventions.md) | 工程与编码规范 |
| [tasks/phase1-tasks.md](docs/tasks/phase1-tasks.md) | 一期任务拆分，每个任务卡可独立交付 |
| [docs/handoff/](docs/handoff/) | 交接记录：进度、关键决策、下一步建议（换账号/换人先读最新的那份） |

## 开发方式

- Trae 项目规则位于 [.trae/rules/](.trae/rules/)，编码前必须遵守。
- 按 [docs/tasks/phase1-tasks.md](docs/tasks/phase1-tasks.md) 的顺序**一次只执行一个任务卡**，完成并自测后再进入下一张。
- 上述文档是唯一依据。**代码与文档不一致时，先改文档，再改代码**，不允许代码先跑偏再回补文档。

## 贡献与安全

- 贡献流程、自测要求与提交规范见 [CONTRIBUTING.md](CONTRIBUTING.md)。
- 安全问题请按 [SECURITY.md](SECURITY.md) 私下报告，不要公开 Issue。
- 本项目为实验/演示性质：仓库内不含真实账号、凭据与生产数据，默认 Compose 拓扑仅用于本地验证。

## 许可证

[MIT License](LICENSE) © 2026 bms-platform contributors

