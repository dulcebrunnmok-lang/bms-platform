# BMS Platform：楼控 + 能耗 + 可视化综合平台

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

## 开发方式

- Trae 项目规则位于 [.trae/rules/project_rules.md](.trae/rules/project_rules.md)，编码前必须遵守。
- 按 [docs/tasks/phase1-tasks.md](docs/tasks/phase1-tasks.md) 的顺序**一次只执行一个任务卡**，完成并自测后再进入下一张。
- 上述文档是唯一依据。**代码与文档不一致时，先改文档，再改代码**，不允许代码先跑偏再回补文档。
