# 性能压测（T70）

覆盖 `docs/architecture.md` 1.2 的四类容量指标：

| 场景 | 脚本 | 指标 |
|---|---|---|
| 接入写入 | `scenarios/ingest_write.py` | 峰值写入 1 万点/秒（目标 2 万） |
| WebSocket 推送 | `scenarios/ws_push.py` | 200 并发用户、每视图 2000 点、端到端 P95 < 2s |
| 历史查询 | `scenarios/ts_query.py` | 单点 1 年曲线 < 1s（AUTO 精度） |
| 并发控制 | `scenarios/control.py` | 下发 → 回读 P95 < 3s（需 `--execute`） |

压测结果与结论见 `docs/performance-test-report.md`。

## 目录

```
perf/
  perflib/            登录、配置、MQTT 发布、STOMP 客户端、统计
  scenarios/          四个压测场景
  tests/              统计与 STOMP 帧解析单元测试
  run_all.py          依次执行全部场景并生成汇总
  perf.example.json   配置模板
  requirements.txt    Python 依赖
```

## 前置条件

1. **平台与依赖已启动**：`deploy/compose/docker-compose.dev.yml` 中的 PostgreSQL、Redis、TDengine、EMQX，
   以及 `platform-server`、`ingest-service`。网关可用 `edge-gateway` 或模拟器。
2. **账号**：压测账号需具备：
   - `rt:value:read`（实时值、历史查询、WebSocket 订阅）
   - `ctl:command:execute` / `ctl:command:read`（控制场景）
   - 对 `projectId` 的数据权限
   - 200 个并发 WebSocket 连接需要至少 40 个账号（每账号最多 5 连接，`api-design.md` 5.2）
3. **点位**：脚本默认通过 `GET /points` 拉取真实点位；也可在配置里写死 `points.ids`。
4. **网关证书**：`deploy/certs/` 下的 `ca.crt` 与 `gw-demo-gw01.crt/key`（先执行 `deploy/scripts/gen-dev-certs.sh`）。
5. **历史数据**：`ts_query` 的单点 1 年验收需要 TDengine 中已有 1 年数据。
   - AUTO 在 1 年范围会选择 1h，并在超过 `maxPoints` 时升到 1d（`ResolutionPlan`）；
   - 建议导入 `bms_agg.st_analog_1h` 与 `bms_agg.st_analog_1d`，否则查询虽然很快但没有数据；
   - 可用 T20 模拟器持续写入，或按 `deploy/tdengine/init-tdengine.sql` 的表结构批量导入。
6. **时钟同步**：端到端延迟按“收到推送时刻 − 数据采样时间戳”计算，压测机与平台必须 NTP 同步。

## 安装

```bash
python -m venv perf/.venv
# Windows
perf\.venv\Scripts\python -m pip install -r perf/requirements.txt
# Linux
perf/.venv/bin/python -m pip install -r perf/requirements.txt
```

## 配置

```bash
cp perf/perf.example.json perf/perf.local.json
# 编辑账号、项目 ID、MQTT 证书路径、点位等
```

`perf/perf.local.json` 与 `perf/results/` 已在 `.gitignore` 中忽略。
相对路径（如 `deploy/certs/ca.crt`）以仓库根目录为基准。

## 执行

```bash
# 单元测试（不依赖服务）
python -m pytest perf/tests -q

# 接入写入：2 万点/秒，60 秒
python perf/scenarios/ingest_write.py --rate 20000 --duration 60

# WebSocket：200 连接 × 2000 点，同时以 1 万点/秒写入，测端到端延迟
python perf/scenarios/ws_push.py --users 200 --points 2000 --ingest-rate 10000 --duration 60

# 历史查询：单点 1 年，8 并发，20 次
python perf/scenarios/ts_query.py --point-id 100001 --years 1 --concurrency 8 --requests 20

# 控制：默认只做预校验；真实下发需 --execute（会写设备）
python perf/scenarios/control.py --concurrency 4 --requests 20
python perf/scenarios/control.py --execute --point-id 100001 --value 1 --requests 5

# 一键执行并生成汇总
python perf/run_all.py --config perf/perf.local.json --duration 60 --users 200 --rate 20000
```

每个脚本都支持 `--json-out <文件>` 输出结构化结果，便于归档到压测报告。

## 参数说明

| 参数 | 适用 | 说明 |
|---|---|---|
| `--config` | 全部 | 配置文件；默认 `perf/perf.local.json`，不存在时用示例 |
| `--duration` / `--warmup` | 全部 | 测量与预热时长（秒） |
| `--rate` | ingest_write | 目标写入速率（点/秒），批次默认 1000 点 |
| `--users` / `--points` | ws_push | 并发连接数与每视图点数（上限 2000） |
| `--with-ingest` / `--no-ingest` | ws_push | 是否同时写入（默认开启） |
| `--ingest-rate` | ws_push | 写入速率（点/秒） |
| `--concurrency` / `--requests` | ts_query、control | 并发数与总请求数 |
| `--execute` | control | 真正下发控制指令（默认只预校验） |

## 结果解读

- `summary.p95Ms`：延迟 P95。`ingest_write` 的 summary 是“单条 MQTT 消息发布耗时（含 QoS1 PUBACK）”，
  不是端到端延迟；端到端延迟看 `ws_push`。
- `errors`：HTTP 非 200、MQTT 发布失败或接收异常的数量。
- `details`：场景参数、实测速率、实际使用的查询精度、控制终态分布等。

## 注意事项

- `control.py` 默认只做预校验，不会改变设备状态；`--execute` 会真实写点，需确认点位可控、网关在线，
  并遵守 `control-safety.md`（项目控制总开关、限频 20 条/秒/项目）。
- 200 个连接需要足够账号；账号不足时脚本会直接报错并给出所需数量。
- 压测会向 TDengine 写入大量数据，建议在独立环境执行，结束后清理 `perf-*` 子表（如需要）。
