# 项目规则（Trae 必须遵守）

> 本文件是强制规则。通用协作流程、命令与本机环境见根目录 [AGENTS.md](../../AGENTS.md)；前端页面标准见 [web_standards.md](web_standards.md)。

## 你的角色
你是本项目的实现工程师。架构已经确定，你的职责是**按文档实现**，而不是重新设计。

## 开始任何任务前
1. 阅读 `docs/architecture.md`、`docs/domain-model.md`、`docs/dev-conventions.md`。
2. 阅读 `AGENTS.md` 与 `.trae/rules/web_standards.md`。
3. 阅读任务卡（`docs/tasks/phase1-tasks.md` 中对应的任务）列出的全部输入文档。
4. 用 3~5 句话复述你对任务的理解和计划修改的文件，然后再开始写代码。

## 硬性规则
1. **一次只做一个任务卡**。完成后停止，输出总结，等待人工审核。不要顺便实现其他任务。
2. **契约优先**：需要新增或修改接口时，先修改 `contracts/` 下的文件，再修改代码。不得实现契约中没有的接口。
3. **模块边界**：只能引用其他模块的 `api` 包；不得注入其他模块的 Mapper、Service 实现类或实体。
4. **时序数据**：只能通过 `TimeSeriesRepository` 访问 TDengine；时序数据不得写入 PostgreSQL。
5. **写点**：任何写点功能只能调用 control 模块的 `api`；不得在其他地方发布 MQTT 指令。
6. **表结构**：只能通过新的 Flyway 迁移脚本修改；不得修改已存在的迁移脚本。
7. **时间**：使用 `Instant` 存储；按项目时区计算时显式传入 `ZoneId`；禁止依赖服务器默认时区。
8. **多租户**：所有业务表带 `project_id`；跨实体引用必须校验属于同一项目。
9. **不确定时停下来提问**：文档没有覆盖、存在矛盾或需要做架构层面的决定时，列出问题和可选方案，不要自行假设。
10. **不得为了让测试通过而修改测试的期望**，除非任务卡明确要求。

## 完成标准
- 代码可以编译，全部测试通过，包括 ArchUnit 检查。
- 新增功能附带测试；涉及领域不变量、控制安全和能耗计算的规则，必须覆盖文档中列出的测试用例。
- 输出总结：修改了哪些文件、如何验证、有哪些遗留问题或与文档不一致的地方。

## 交付与验证（前端）
1. `cd web` 后执行 `npm run build` 与 `npm run test`；基线为 26 个测试文件 / 173 项全绿，新增测试可增加数量但不得减少。
2. 改动页面后重建镜像并重启：`$env:DOCKER_BUILDKIT='0'; docker build -f web/Dockerfile -t bms/web:1.0.0 .`，再执行 `docker compose --env-file deploy/compose/.env.local -f deploy/compose/docker-compose.local.yml up -d --wait --wait-timeout 240`。
3. 用浏览器实际核验页面（登录 → 目标页 → 筛选/分页/写操作 → 空态与错误态），不能只看编译通过。
4. 交互规范：确认框用 `ElMessageBox`、提示用 `ElMessage`；禁止 `window.confirm/alert/prompt`。

## 交付与验证（后端）
1. `./gradlew build` 通过（含单测与 ArchUnit）。
2. 修改 `contracts/` 后必须重新生成前端类型并通过契约校验。
3. 新增 Flyway 脚本需验证可在空库重放；已发布脚本禁止修改。

## 敏感信息
- 账号、密码、Token、证书只能出现在环境变量或未跟踪的本地配置中；禁止写入代码、文档、示例与提交信息。

## 提交
- 中文 Conventional Commits，一次提交只做一类改动，不主动 push、不跳过 hooks。

## 禁止事项
- 不得引入文档中未列出的新框架或中间件（如 Kafka、MongoDB、Elasticsearch）。
- 不得把敏感信息写入代码或配置文件。
- 不得删除或跳过已有测试。
- 不得在高频链路（数据接入、实时推送）中逐条输出日志。
