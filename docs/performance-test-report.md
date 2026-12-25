# 性能压测报告（T70）

> 版本：v1.0　日期：2026-12-25
> 依据：`docs/architecture.md` 1.2、`docs/api-design.md` 第 3、5 节、`docs/mqtt-protocol.md` 第 4 节
> 脚本：`perf/`（使用说明见 `perf/README.md`）

## 1. 结论

本任务交付了覆盖四类容量指标的压测脚本，以及可重复执行的执行与记录方法：

| 交付物 | 位置 |
|---|---|
| 接入写入压测（MQTT QoS1 批量上行） | `perf/scenarios/ingest_write.py` |
| WebSocket 推送压测（STOMP + 端到端延迟） | `perf/scenarios/ws_push.py` |
| 历史查询压测（`POST /ts/query`） | `perf/scenarios/ts_query.py` |
| 并发控制压测（`prepare` 预校验 / `execute` 下发回读） | `perf/scenarios/control.py` |
| 一键执行与汇总 | `perf/run_all.py` |
| 公共库（登录、MQTT、STOMP、统计）与单测 | `perf/perflib/`、`perf/tests/` |

**本轮验证范围**：脚本通过 Python 语法编译，`perf/tests` 的 7 个单元测试全部通过
（分位数、统计器、STOMP 帧编解码），四个场景与 `run_all.py` 的 CLI 均可正常加载。

**未执行实测的原因**：本次执行环境没有 Docker、EMQX、TDengine、PostgreSQL 与运行中的平台服务，
无法构造真实数据链路。因此本文第 6 节给出标准环境下的执行步骤，第 7 节是结果记录模板；
各项指标需在部署环境执行后回填，**当前不能宣称已达标**。

## 2. 测试目标与判定标准

| 容量项 | 基线（architecture 1.2） | 脚本 | 判定 |
|---|---|---|---|
| 峰值写入 | 1 万点/秒，目标 2 万点/秒 | `ingest_write.py --rate 20000` | 实测写入 ≥ 20000 点/秒，失败 0，接入无积压 |
| 实时推送 | 200 并发用户；单画面 ≤2000 点；端到端 P95 < 2s | `ws_push.py --users 200 --points 2000` | 200 连接全部就绪；P95 < 2000 ms |
| 历史查询 | 单点 1 年曲线 < 1s | `ts_query.py --years 1` | P95 < 1000 ms 且返回数据非空 |
| 控制响应 | 下发 → 回读 P95 < 3s（不含设备动作） | `control.py --execute` | 终态延迟 P95 < 3000 ms，SUCCESS 占比符合预期 |
| 点位规模 | 5 万点/项目 | 数据准备 | 点位总数 ≥ 50000，导入与查询正常 |
| 可用性 | 99.9%；网关断网 72h 不丢 | 见 T71/运维 | 不在本脚本范围，由 T71 演练与监控验证 |

## 3. 测试环境

### 3.1 软件版本

| 组件 | 版本 |
|---|---|
| 平台核心服务 | Java 21 + Spring Boot 3（`platform-server`） |
| 数据接入 | Java 21（`ingest-service`，共享订阅 `$share/ingest/+/+/data`） |
| PostgreSQL | 16（`deploy/compose/docker-compose.dev.yml`） |
| Redis | 7.2 |
| TDengine | 3.3.6.13 |
| EMQX | 5.8.4（仅 8883，mTLS） |
| 压测机 | Python 3.11+，`httpx` / `paho-mqtt` / `websockets` |

### 3.2 硬件建议（标准版，供部署时参考）

| 角色 | 建议配置 |
|---|---|
| 平台核心服务 | 8 vCPU / 16 GB，2 实例 |
| 数据接入服务 | 4 vCPU / 8 GB，2 实例 |
| TDengine | 8 vCPU / 16 GB / SSD |
| EMQX | 4 vCPU / 8 GB |
| PostgreSQL / Redis | 4 vCPU / 8 GB |
| 压测机 | 4 vCPU / 8 GB，与被测系统同网段，NTP 同步 |

> 以上为容量规划建议，不是本次实测数据。正式验收应记录实际硬件与部署拓扑。

## 4. 测试方法与口径

### 4.1 接入写入

- 以示例网关证书（`CN=demo/gw01`）连接 EMQX 8883，向 `demo/gw01/data` 发布消息。
- 信封符合 `contracts/mqtt/envelope.schema.json`：`v=1`、26 位 ULID `mid`、毫秒 `ts`、
  `type=data`、`body.pts` 为 `[pointId, ts, val, q]`，每批最多 1000 点。
- 速率控制：每轮发送 `batchSize` 点，按 `batchSize / rate` 间隔循环；点位轮转，避免只写固定子集。
- 统计：实际写入点数 / 测量时长，以及单条消息发布耗时（含 QoS1 PUBACK）；写入失败计为错误。
- 端到端链路的完整性由 `ws_push` 的延迟与接入服务指标共同判定。

### 4.2 WebSocket 推送

- 每个连接使用一个账号（每账号最多 5 个连接），STOMP CONNECT 帧携带
  `Authorization: Bearer {token}` 与 `X-Project-Id`（`api-design.md` 5.1）。
- 订阅 `/user/queue/rt` 后，向 `/app/rt.subscribe` 发送 `{viewId, pointIds}`；
  单视图最多 2000 点（`api-design.md` 5.2）。
- 预热期丢弃订阅快照；测量期只统计时间戳不早于测量开始的数据。
- **延迟口径**：`收到推送时刻 − item 的设备采样时间戳`，即“设备变化 → 页面收到”的端到端延迟，
  包含 500 ms 合并窗口与网络耗时，不含设备自身采集周期。
- 同时后台以 `--ingest-rate` 写入，保证推送有持续数据源；也可 `--no-ingest` 只测空载推送能力。

### 4.3 历史查询

- `POST /api/v1/ts/query`，`resolution=AUTO`，1 年范围；按 `ResolutionPlan`：
  ≤1 年选择 1h，估算 8761 点超过 `maxPoints=2000` 时升到 1d。
- 记录每次 HTTP 延迟、实际使用精度与返回点数；P95 < 1000 ms 且返回数据非空才判定通过。
- 若需要验证原始数据查询，可加 `--resolution RAW`，但 1 年 RAW 不属于 1.2 的验收口径。

### 4.4 并发控制

- 默认只调用 `POST /control/commands:prepare`，测量校验流水线延迟与拒绝率，**不写设备**。
- `--execute` 时：`prepare` → `POST /control/commands`（携带唯一 `Idempotency-Key`）→
  轮询 `GET /control/commands/{id}` 直到 `SUCCESS / FAILED / TIMEOUT / REJECTED`。
- 终态延迟即“下发 → 回读确认”的耗时；`TIMEOUT` 按失败统计，但按 `control-safety.md` 5 节，
  其语义是“执行结果未知”，不能当作设备未动作。
- 项目级限频为 20 条/秒（`control-safety.md` 4 节），脚本默认 4 并发 + 0.2s 间隔，避免被限频干扰。

## 5. 数据准备

1. **账号**：至少 1 个具备 `rt:value:read` 的账号；200 连接需至少 40 个账号（每账号 5 连接）。
2. **点位**：脚本自动 `GET /points?page=1&size=200` 分页拉取真实点位，保证接入侧“点位归属校验”通过；
   也可在配置 `points.ids` 写死。
3. **5 万点位规模**：通过 T15 批量导入或 T20 模拟器生成；确认 `GET /points` 总数为 5 万。
4. **1 年历史数据**：
   - AUTO 在 1 年范围使用 `bms_agg.st_analog_1h`，超 2000 点升到 `bms_agg.st_analog_1d`；
   - 需预先写入这两张降采样超级表（每点位 1h 约 8760 行、1d 约 366 行）；
   - 只写原始表 `bms_raw.st_analog` 不会自动补齐历史降采样（流计算只处理创建后的新数据），
     会导致查询“很快但没有数据”，不能据此判定通过。
5. **网关在线**：控制场景需要目标网关在线且已生效最新配置版本，否则校验步骤 7 会拒绝（CTL-007）。

## 6. 执行步骤

```bash
# 0. 依赖与配置
python -m venv perf/.venv
perf/.venv/bin/python -m pip install -r perf/requirements.txt
cp perf/perf.example.json perf/perf.local.json   # 填入账号、项目 ID、证书与点位

# 1. 单元测试
perf/.venv/bin/python -m pytest perf/tests -q

# 2. 单场景（建议先小流量冒烟，再逐步加压）
perf/.venv/bin/python perf/scenarios/ingest_write.py --rate 2000 --duration 30
perf/.venv/bin/python perf/scenarios/ws_push.py --users 10 --points 200 --duration 30

# 3. 正式压测（每项独立执行，避免相互干扰；或使用 run_all）
perf/.venv/bin/python perf/scenarios/ingest_write.py --rate 20000 --duration 300 --json-out perf/results/ingest.json
perf/.venv/bin/python perf/scenarios/ws_push.py --users 200 --points 2000 --ingest-rate 10000 --duration 300 --json-out perf/results/ws.json
perf/.venv/bin/python perf/scenarios/ts_query.py --years 1 --concurrency 8 --requests 40 --json-out perf/results/ts.json
perf/.venv/bin/python perf/scenarios/control.py --execute --requests 5 --json-out perf/results/control.json

# 4. 一键执行
perf/.venv/bin/python perf/run_all.py --config perf/perf.local.json --duration 300 --users 200 --rate 20000
```

压测期间需同步观察：

- 接入服务指标：接收点数、丢弃原因（未找到点位 / 非本网关 / 停用）、TDengine 写入耗时、Redis 快照延迟；
- EMQX Dashboard：连接数、消息速率、丢弃/积压；
- TDengine：`SHOW TABLE DISTRIBUTED`、慢查询、磁盘与 CPU；
- 平台服务：JVM GC、HTTP P95、WebSocket 会话数、Redis Stream 消费滞后（`XINFO GROUPS`）；
- Grafana：`deploy/grafana/bms-overview.json` 中的写入速率、推送延迟、网关在线率。

## 7. 结果记录

| 场景 | 目标 | 实测 | 结论 | 备注 |
|---|---|---|---|---|
| 接入写入 | ≥ 20000 点/秒，失败 0 | 未执行 | 待测 | 本轮环境无 EMQX/TDengine |
| WebSocket 推送 | 200 连接 × 2000 点，P95 < 2000 ms | 未执行 | 待测 | 需 ≥40 个账号 |
| 历史查询 | 单点 1 年 P95 < 1000 ms | 未执行 | 待测 | 需先导入 1h/1d 历史数据 |
| 并发控制 | 下发→回读 P95 < 3000 ms | 未执行 | 待测 | 需可控点位与在线网关 |
| 5 万点位 | 点位规模 ≥ 50000 | 未执行 | 待测 | 由导入/模拟器准备 |

执行后请把每个场景的 `--json-out` 结果归档，并把上表“实测/结论”补齐。
判定通过需同时满足：`errors=0`（或已解释）、P95 达标、返回数据非空、无线程/连接异常。

## 8. 已知限制与风险

1. **时钟偏差**：端到端延迟依赖压测机与平台的时钟一致性；未做 NTP 同步时结果不可信。
2. **压测机瓶颈**：200 个 WebSocket 连接与 2 万点/秒 MQTT 发布可能先压满压测机网卡或 CPU，
   建议压测机与被测系统分离，并先做空载基线。
3. **账号数量**：每用户最多 5 个连接，账号不足会导致脚本直接退出；不要通过修改服务端限制来“绕过”。
4. **历史数据真实性**：只有降采样表有数据时查询才具有意义；空表查询不能代表容量达标。
5. **控制安全**：`--execute` 会真实写点，必须先确认点位可控、项目控制总开关开启、网关在线，
   并在非生产或检修窗口执行；`TIMEOUT` 必须按“执行结果未知”处理。
6. **单机结论**：以上结果只在被测拓扑（单节点/双节点）内有效；扩容后需重新压测。

## 9. 后续行动

1. 在标准版环境执行第 6 节步骤，回填第 7 节结果；未达标时优先排查：
   - 接入写入：TDengine 批量大小、`ingest-service` 实例数、EMQX 共享订阅分配；
   - 推送延迟：Redis Stream 消费滞后、500 ms 合并窗口、单连接订阅点数；
   - 历史查询：是否命中降采样表、`maxPoints` 与精度选择、TDengine 磁盘 IO；
   - 控制：网关回执耗时、限频与互锁校验、分布式锁竞争。
2. 把压测纳入版本发布前的回归清单，保留每次结果用于容量趋势对比。
