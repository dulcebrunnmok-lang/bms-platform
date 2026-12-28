# 用 Trae 协作开发：上手与交接指南

> 目标：任何人（或任何 AI 会话）打开这个仓库，不需要口头交接，就能完成「改代码 → 自测 → 部署 → 验收」。
> 规则性内容见根目录 [AGENTS.md](../AGENTS.md) 与 `.trae/rules/`；本文件讲流程、模板与现状。

## 1. 适用对象

- 新加入的开发者（第一次接触本项目）。
- 使用 Trae 修改/优化项目的协作者。
- 需要把任务交给 AI 完成的负责人（按第 4 节模板描述需求即可）。

## 2. 环境准备

| 依赖 | 版本 | 说明 |
| --- | --- | --- |
| Docker Desktop | 含 WSL2 | 运行 PostgreSQL / TDengine / EMQX / Redis / 各服务 |
| Node.js | 20 LTS | 前端构建与测试 |
| JDK | 21 | 后端（Gradle Wrapper 自带） |
| Python | 3.12 + uv | analytics-service |

Windows 注意事项：

- 仓库真实路径 `F:\AI代码仓库`，`C:\bmsrepo` 是指向它的 Junction；Docker 命令在 `C:\bmsrepo` 下执行。
- PowerShell 5 不支持 `&&` / `||`；镜像构建前需要 `$env:DOCKER_BUILDKIT='0'`。

## 3. 第一次启动

```powershell
# 1) 起全套服务（首次会拉镜像，耗时较长）
docker compose --env-file deploy/compose/.env.local -f deploy/compose/docker-compose.local.yml up -d --wait --wait-timeout 240

# 2) 确认全部 Healthy
docker compose -f deploy/compose/docker-compose.local.yml ps
```

3. 打开 <http://localhost:8088>，用部署方提供的本地管理员账号登录（凭据只在本地未跟踪配置中，不要写进仓库）。
4. 顶部项目选择「示例项目」，应能看到实时监控、组态画面、能耗等数据。
5. 自检通过标准：实时监控有实时值、组态画面能打开、能耗总览有统计卡。

前端独立开发（可选）：

```powershell
cd web
npm install
npm run dev        # 本地热更新，接口默认代理到容器
```

## 4. 把任务交给 Trae：描述模板

```
【目标】一句话说明要达成的业务结果。
【范围】允许改动的目录/页面；不允许改动的部分。
【口径】关键业务规则或数据口径（例如：账单=计费表当月日结算用量×当月生效单价）。
【验收】可观察的完成标准（页面看到什么、接口返回什么、测试通过）。
【约束】遵循 AGENTS.md 与 .trae/rules；不要改契约外接口；不要动已完成模块。
```

好的示例：

> 在「费率与账单」页增加按能源类型筛选账单的能力。范围仅限 `web/src/modules/energy/views/TariffBillsView.vue` 与必要 api 封装。口径：筛选只影响展示，金额合计按筛选后行汇总。验收：选择“电”后表格只剩电类计费表，统计卡金额随之变化；`npm run build`、`npm run test` 通过。

不好的示例（AI 无法验收）：

> 优化一下能耗页面。

## 5. 常见任务的标准做法

| 任务 | 步骤 |
| --- | --- |
| 新增页面 | 路由 `web/src/router/index.ts` → 页面 `web/src/modules/<域>/views/*.vue` → api 封装 → 菜单与权限（`AppLayout.vue` + Flyway 权限种子）→ 按列表页清单实现 → build/test → 浏览器核验 |
| 新增/改接口 | 先改 `contracts/openapi/*.yaml` → 重新生成类型 → 后端 Controller/DTO/Service → 前端 api 封装 → 契约测试 |
| 新增数据字段 | Flyway 迁移（只增不改）→ 实体/DTO/MapStruct → 前端类型 → 页面展示 → 验证空库重放 |
| 修 Bug | 先复现（页面或单测）→ 定位最小改动点 → 补回归测试（前端 173 项不得减少）→ 验证 → 提交 |
| 性能优化 | 先量化（接口耗时/渲染帧率/查询计划）→ 只改瓶颈 → 对比数据写进提交说明 |

## 6. 验收清单（人工审核用）

1. 变更是否只覆盖任务范围（`git diff --stat` 自查）。
2. 前端：`npm run build`、`npm run test` 通过；页面真实可用（不是只有代码）。
3. 后端：`./gradlew build` 通过；契约与迁移脚本符合规则。
4. 无凭据、无调试日志、无 `window.confirm`、无被注释掉的死代码。
5. 提交信息是中文 Conventional Commits，一个提交一件事。

## 7. 当前模块状态（2026-12）

前端（`web/src/modules`）——全部完成商业化重构：

| 模块 | 页面 |
| --- | --- |
| monitor | 实时监控、历史曲线 |
| alarm | 活动告警、历史告警、告警规则、通知策略 |
| graphic | 画面列表、组态编辑器、组态运行态、楼层平面图 |
| energy | 能耗总览、分项与排名、计量与结算、费率与账单 |
| ai | AI 能耗异常 |
| strategy | 策略联动 |
| report | 报表 |
| asset | 资产与点位、采集配置 |
| system | 用户管理、角色权限、审计日志、控制设置 |
| ops | 系统运维 |
| auth/system | 登录、403 |

后端（`platform-server`）：iam / asset / realtime / control / alarm / energy / schedule / graphic / report / ops 均已实现，ArchUnit 架构检查生效。
数据侧：`ingest-service`、`analytics-service`、`edge-gateway`、`simulators` 可独立运行。

已知限制：

- 演示环境部分点位近 30 天无历史数据，历史曲线与点位统计显示“—”，属数据为空而非缺陷。
- 演示凭据仅用于本地，生产部署必须替换（见 `deploy/compose/.env.local`）。

## 8. 常见坑（都已踩过）

1. 前端改完不重建镜像，页面不会更新——必须 `docker build` + `compose up -d`。
2. Windows 下 `docker build` 需关闭 BuildKit，否则失败。
3. PowerShell 5 里 `cd a && npm run build` 会在解析阶段报错，用 `;` 并判断 `$LASTEXITCODE`。
4. `el-radio-button` / `el-checkbox` 在 Element Plus 2.8 使用 `value` 而不是 `label`。
5. 确认框用 `ElMessageBox`，它是 Promise，取消会 reject，必须 `catch` 后 `return`。
6. `onBeforeRouteLeave` 返回 `Promise<boolean>` 才能等待用户确认。
7. 项目切换后必须清空旧列表，否则会看到上一个项目的数据。
8. 修改 `web/src/api/generated/*` 无效——它由契约生成，改契约再重新生成。
9. 时间参数使用 ISO 字符串；`to` 记得 `T23:59:59`，否则当天数据缺失。
10. 分页筛选变化要重置到第 1 页，否则出现空页。
11. 统计卡口径必须与表格一致（本页/本期/筛选后），避免“数字对不上”。
12. 图表容器隐藏时初始化会得到 0 宽高，切换视图后需 `resize()`。
13. 服务端返回的质量码不完整时，前端要显式提示，不要静默显示为正常。
14. 演示环境 TDengine 重启后历史数据可能为空，别误判为接口故障。
15. 新增权限码要同时改：后端 `@PreAuthorize`、Flyway 权限种子、前端 `hasPermission`、路由 `meta.permission`。
16. CSV 导出加 UTF-8 BOM，否则 Excel 中文乱码。
17. 金额与用量使用两位小数展示，原始计算不要在前端做二次取整。
18. 不要用 `window.confirm`，浏览器测试无法稳定处理原生弹窗。
19. 提交前跑 `prettier`，否则 diff 噪音会掩盖真实改动。
20. 不要在仓库文档、代码、提交信息里写任何真实凭据。

## 9. 交接检查单

- [ ] 能独立启动整套服务并登录
- [ ] 能说出前端页面标准（统计卡/筛选/空态/分页/导出）
- [ ] 知道改接口要先改 `contracts/`
- [ ] 知道 Flyway 只能新增迁移
- [ ] 知道前端交付要 build + test + 重建镜像 + 浏览器核验
- [ ] 知道提交信息用中文 Conventional Commits
- [ ] 遇到文档未覆盖的问题会停下来提问
