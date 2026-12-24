# 网关—平台 MQTT 协议

> 版本：v1.0　依赖：architecture.md v1.0、domain-model.md v1.0
> 适用：M03 采集网关、M04 数据接入、M06 控制、M12 系统运维

## 0. 修订
| # | 修订 | 理由 |
|---|---|---|
| B1 | 网关配置采用“MQTT 通知 + HTTPS 拉取”方式，网关通过 mTLS 访问平台 8443 端口 | 万级点位的完整配置可达数 MB，超过 MQTT 单条消息的合理大小。拉取仍由网关主动发起，不破坏“平台不向 OT 区开放入站端口”的原则 |
| B2 | 防火墙放行规则：OT → IT 的 8883（MQTT）和 8443（网关配置接口） | 对应 B1 |

## 1. 总体约定
- 协议：MQTT 5，TLS 1.2+，双向证书认证。
- Client ID：网关使用 `gw-{projectCode}-{gatewayCode}`；平台服务使用 `svc-{服务名}-{实例ID}`。
- 编码：UTF-8 JSON。字段名使用 camelCase，以紧凑优先。
- ID：`pointId`、`cmdId` 等 64 位 ID 在 MQTT 中使用 JSON 数字。消费方只有 Java 和 Python，不存在精度问题；**前端永远不直接消费 MQTT**。
- 时间：一律使用 Unix 毫秒时间戳（UTC）。
- 单条消息上限：256 KB（EMQX 的 `max_packet_size` 设置为 1 MB，保留余量）。

## 2. 主题清单
`{p}` = 项目编码，`{gw}` = 网关编码。

| 主题 | 方向 | QoS | Retain | 说明 |
|---|---|---|---|---|
| `{p}/{gw}/data` | 上行 | 1 | 否 | 点位数据（实时 + 补传） |
| `{p}/{gw}/status` | 上行 | 1 | **是** | 在线状态与心跳；遗嘱消息也发到此主题 |
| `{p}/{gw}/cmd/ack` | 上行 | 1 | 否 | 指令执行回执 |
| `{p}/{gw}/config/ack` | 上行 | 1 | 否 | 配置生效回执 |
| `{p}/{gw}/discovery/result` | 上行 | 1 | 否 | 设备自动发现结果 |
| `{p}/{gw}/cmd` | 下行 | 1 | 否 | 写点指令 |
| `{p}/{gw}/config` | 下行 | 1 | **是** | 配置变更通知 |
| `{p}/{gw}/discovery` | 下行 | 1 | 否 | 发起设备自动发现 |

平台订阅方式：
- M04：`$share/ingest/+/+/data`、`$share/ingest/+/+/status`（共享订阅，多实例负载均衡）
- M06：`$share/control/+/+/cmd/ack`
- M12：`$share/ops/+/+/config/ack`、`$share/ops/+/+/discovery/result`

### 2.1 ACL
- 网关只能发布 `{p}/{gw}/` 下的上行主题，只能订阅 `{p}/{gw}/` 下的下行主题，`{p}` 和 `{gw}` 必须与证书 CN 一致。
- 平台服务账号按服务授权，不使用通配的超级账号。
- 禁止所有客户端订阅 `#`。

## 3. 消息信封
所有消息使用统一外层结构：
```json
{
  "v": 1,
  "mid": "01J8Z3K7Q9...",
  "ts": 1735689600123,
  "type": "data",
  "body": { }
}
```
| 字段 | 说明 |
|---|---|
| v | 协议主版本。新增字段不升级版本；不兼容变更才升级。平台同时支持当前版本 N 和上一版本 N-1 |
| mid | 消息 ID（ULID），用于去重和排查 |
| ts | 发送时间 |
| type | `data` / `status` / `cmd` / `cmdAck` / `config` / `configAck` / `discovery` / `discoveryResult` |

消费方**必须忽略未知字段**，以保证向前兼容。

## 4. 上行数据 `data`
```json
{
  "v": 1, "mid": "...", "ts": 1735689600123, "type": "data",
  "body": {
    "cfgVer": 42,
    "bf": false,
    "pts": [
      [100001, 1735689600000, 23.5, 0],
      [100002, 1735689600000, 1, 0],
      [100003, 1735689599000, 128734.2, 0]
    ]
  }
}
```
- `pts` 中每一项为 `[pointId, ts, val, q]`，使用数组而不是对象，体积约为对象写法的 40%。
- `ts` 为**设备侧采样时间**（网关时钟）；`val` 为**已换算的工程量**（domain-model 修订 A1）；`q` 为质量码（domain-model 7.3）。
- 通讯失败时，`val` 为 `null`，`q` 带 `COMM_FAIL`。
- `cfgVer`：生成数据时使用的配置版本。M04 发现数据中的点位不属于该网关，或者已停用时，丢弃该条数据并计数（不报错，防止配置切换期间的告警刷屏）。
- 每条消息最多 1000 个点，或大小不超过 256 KB，以先达到者为准。
- 发送策略：网关按 **1 秒或攒满 1000 点** 触发一次发送。

### 4.1 上报规则（网关端执行）
| 点位类型 | 规则 |
|---|---|
| ANALOG | 变化超过 `store_deadband` 时上报；否则在 `heartbeat_s` 周期到达时强制上报 |
| DIGITAL / ENUM | 值变化时立即上报；否则按 `heartbeat_s` 上报 |
| ACCUM | 每个采集周期都上报（能耗计算需要密集读数）；读数不变时按 `heartbeat_s` 上报 |
| 质量码变化 | 立即上报 |

### 4.2 断线缓存与补传
- 网关与 EMQX 断开期间，数据写入本地缓存（SQLite WAL 模式），**最多保留 72 小时**，超出后按时间先后淘汰最早的数据。
- 恢复连接后：实时数据优先；补传数据使用 `bf: true` 单独打包，所有点的 `q` 同时带上 `BACKFILL` 位；补传速率限制为 2000 点/秒。
- 只有收到 PUBACK 的批次才从本地缓存中删除（至少一次投递）。平台侧按 `(pointId, ts)` 幂等写入，TDengine 对相同时间戳会覆盖写入，天然满足幂等。

## 5. 状态 `status`
### 5.1 上线与遗嘱
- 连接成功后立即发布：`body.state = "ONLINE"`（Retain）。
- 连接时注册遗嘱消息：`body.state = "OFFLINE"`、`body.reason = "LWT"`（Retain）。
- 正常关闭前主动发布：`state = "OFFLINE"`、`reason = "SHUTDOWN"`。

### 5.2 心跳（每 30 秒）
```json
{
  "type": "status",
  "body": {
    "state": "ONLINE",
    "swVer": "1.0.3",
    "appliedCfgVer": 42,
    "clockOffsetMs": -35,
    "uptimeS": 86400,
    "cpuPct": 12.5, "memPct": 41.0, "diskPct": 23.0,
    "backlog": 0,
    "channels": [
      {"id": 2001, "state": "OK", "devOk": 18, "devFail": 1, "pollCycleMs": 4200}
    ]
  }
}
```
- `clockOffsetMs`：网关时钟与 NTP 的偏差。绝对值超过 2000 ms 时，M12 产生“时钟偏差”告警。
- `backlog`：本地缓存中待补传的点数。
- `pollCycleMs`：通道完成一轮轮询的实际耗时。如果明显大于配置的采集周期，说明通道过载，M12 产生提示。
- 平台判定离线：收到 `OFFLINE`，**或** 90 秒内未收到任何心跳。

## 6. 配置下发 `config`
流程：
```
M02 配置变更 → gateway.config_version + 1
→ 平台发布 {p}/{gw}/config：{"type":"config","body":{"version":43}}（Retain）
→ 网关比较版本号，如果新版本大于已生效版本：
   GET https://{platform}:8443/gw-api/v1/config?version=43（mTLS）
→ 网关校验配置 → 原子切换（先完整加载新配置，再替换旧配置；失败则保留旧配置）
→ 发布 {p}/{gw}/config/ack
```
- 网关启动时也必须执行一次拉取，Retain 消息可以保证网关一上线就能拿到最新版本号。
- 配置接口返回的内容：网关信息、通道列表、通信设备列表、点位列表（仅包括 `enabled=true` 且属于该网关的点位，含地址、换算、死区、心跳、是否可写和写优先级）。
- `configAck`：
```json
{"type":"configAck","body":{"version":43,"result":"APPLIED","errors":[{"pointId":100009,"code":"ADDR_INVALID","msg":"..."}]}}
```
  - `result`：`APPLIED`（全部生效）/ `PARTIAL`（部分点位有错误，其他点位已生效）/ `REJECTED`（整体失败，仍使用旧版本）。

## 7. 指令 `cmd` 与回执 `cmdAck`
### 7.1 下行指令
```json
{
  "type": "cmd",
  "body": {
    "cmdId": 880001,
    "pointId": 100020,
    "action": "WRITE",
    "value": 22.5,
    "priority": 8,
    "expireAt": 1735689630000,
    "readback": {"delayMs": 2000, "tolerance": 0.1, "timeoutMs": 10000}
  }
}
```
- `action`：`WRITE`（写值）/ `RELEASE`（释放控制：BACnet 在相同优先级写入 NULL；Modbus 不支持，网关返回 `UNSUPPORTED`）。
- `priority`：只有 BACnet 使用。
- 网关规则：
  1. 当前时间超过 `expireAt` 时**拒绝执行**，返回 `EXPIRED`。
  2. 按 `cmdId` 去重：最近 1000 条已处理的指令，重复收到时只返回原结果，不再执行。
  3. 网关本地再次校验点位 `writable` 和取值范围（**纵深防御**，即使平台校验已通过）。
  4. 同一点位的指令串行执行。

### 7.2 回执（分阶段上报）
```json
{"type":"cmdAck","body":{"cmdId":880001,"stage":"CONFIRMED","readback":22.5,"code":"OK","msg":null}}
```
| stage | 含义 |
|---|---|
| RECEIVED | 网关已收到并通过本地校验 |
| WRITTEN | 设备已接受写入（协议层成功） |
| CONFIRMED | 回读值与目标值的偏差在容差范围内 |
| FAILED | 失败，查看 `code` |

失败代码：`EXPIRED`、`NOT_WRITABLE`、`OUT_OF_RANGE`、`COMM_FAIL`、`DEVICE_REJECT`（设备拒绝，如 BACnet 返回 write-access-denied）、`READBACK_MISMATCH`、`READBACK_TIMEOUT`、`UNSUPPORTED`、`BUSY`。

## 8. 设备自动发现
- 下行 `discovery`：`{"channelId":2001,"kind":"BACNET_WHOIS","params":{"lowLimit":0,"highLimit":4194303},"reqId":"..."}`。
- 上行 `discoveryResult`：分批上报设备与对象（设备实例、对象类型、实例号、对象名、描述、单位），`final: true` 表示结束。
- M12 收到后写入“发现结果暂存区”，由用户在页面中确认后再生成通信设备和点位，**发现结果不会自动变成正式配置**。
- 一期支持 BACnet Who-Is 和对象列表读取；Modbus 没有标准的发现机制，不支持自动发现。

## 9. 时间同步
- 网关必须配置 NTP（优先使用平台区内的 NTP 服务器）。
- 网关在采集时使用本机时间作为 `ts`。如果设备在数据中自带时间戳（部分能耗表），优先使用设备时间。
- M04 发现 `|rts - ts| > 5 分钟` 且数据不是补传数据时，记录时钟异常计数。

## 10. 性能目标
| 指标 | 目标 |
|---|---|
| 单网关点位数 | ≤ 5000 |
| 单网关上行 | ≤ 2000 点/秒（持续） |
| 网关采集到平台入库的延迟 | P95 < 1 秒（不含采集周期本身） |
| 断网恢复后补传完 72 小时数据 | 2 小时内 |
