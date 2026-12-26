# REST 与 WebSocket 接口规范

> 版本：v1.0　依赖：architecture.md、domain-model.md、mqtt-protocol.md
> 本文定义通用规范和接口清单；每个接口的完整字段以 `contracts/openapi/*.yaml` 为准。

## 0. 修订
| # | 修订 | 理由 |
|---|---|---|
| C1 | 多节点实时推送不使用 Redis Pub/Sub，改为：每个核心服务节点以独立的消费者组 `push-{nodeId}` 消费 `ev:pt:{projectId}`，并按本节点的订阅进行过滤 | 共享消费者组只会把每条事件发给一个节点，导致其他节点上的用户收不到推送；Pub/Sub 不持久，节点短暂卡顿时会丢消息。独立消费者组相当于广播，并支持断点续读 |
| C2 | 告警处理（M07）仍使用共享消费者组 `alarm` | 每个事件只需处理一次 |

节点消费者组的生命周期：节点启动时从 `$`（最新位置）创建消费者组，正常停机时删除；定时任务清理空闲超过 10 分钟的消费者组。

## 1. 通用规范
| 项目 | 规范 |
|---|---|
| 前缀 | 前端接口 `/api/v1`；网关接口 `/gw-api/v1`（mTLS，8443）；开放接口 `/open-api/v1`（二期） |
| 风格 | 资源名用复数名词、kebab-case，如 `/api/v1/field-devices`；不符合资源语义的操作使用 `POST /resources/{id}:action`，如 `/alarms/{id}:ack` |
| 字段 | camelCase |
| ID | **一律以字符串传输**（雪花 ID 超出 JS 数字精度） |
| 时间 | 业务字段使用 ISO 8601 UTC 字符串（`2025-01-01T00:00:00Z`）；时序数据数组中使用毫秒时间戳（体积小） |
| 枚举 | 大写字符串，与数据库一致 |
| 项目上下文 | 请求头 `X-Project-Id`。除登录和项目列表外的所有接口都必须携带；服务端校验用户是否有该项目的权限 |
| 幂等 | 所有会产生副作用的创建类接口支持 `Idempotency-Key` 请求头；**控制接口必须携带** |

### 1.1 成功响应
- 直接返回资源本身，不使用 `{code, data}` 包装，靠 HTTP 状态码表达结果。
- 创建：`201` + 资源；更新：`200` + 资源；删除：`204`。
- 分页：
```json
{"items": [], "total": 1234, "page": 1, "size": 20}
```
  - 参数：`page`（从 1 开始）、`size`（默认 20，最大 200）、`sort=field,asc|desc`。
  - 告警历史、审计日志等大表使用游标分页：`cursor` + `size`，返回 `{"items":[],"nextCursor":"..."}`。

### 1.2 错误响应（RFC 9457 Problem Details）
```json
{
  "type": "about:blank",
  "title": "控制请求被拒绝",
  "status": 422,
  "code": "CTL-004",
  "detail": "目标值 35 超出允许范围 [16, 30]",
  "traceId": "4bf92f3577b34da6",
  "errors": [{"field": "value", "message": "超出范围"}]
}
```
| HTTP | 场景 |
|---|---|
| 400 | 参数格式错误 |
| 401 | 未登录或 Token 失效 |
| 403 | 没有功能权限或数据权限 |
| 404 | 资源不存在，**或资源属于其他项目**（不暴露资源是否存在） |
| 409 | 冲突：乐观锁版本冲突、编码重复、状态不允许 |
| 422 | 业务规则校验失败（如违反领域不变量、控制被拒绝） |
| 429 | 限流 |

业务错误码格式：`{模块缩写}-{三位数字}`，各模块的错误码在模块代码的 `api` 包中统一定义。
模块缩写：IAM、AST（资产）、RT（实时）、CTL、ALM、ENG、SCH（策略）、GFX、RPT、OPS、AI。

## 2. 认证与权限
- 登录：`POST /api/v1/auth/login` → 返回 Access Token（JWT，有效期 30 分钟）；Refresh Token（有效期 7 天）写入 HttpOnly、Secure、SameSite=Strict 的 Cookie。
- 刷新：`POST /api/v1/auth/refresh`。每次刷新都会更换 Refresh Token；旧 Token 被重复使用时，吊销该用户的全部会话。
- 请求头：`Authorization: Bearer {accessToken}`。
- 权限码格式：`{模块}:{资源}:{动作}`，如 `ast:point:write`、`ctl:command:execute`。
- 数据权限：角色绑定“项目 + 空间子树”。查询接口自动按空间子树过滤，控制和告警确认等操作同样受限。
- 登录安全：连续失败 5 次锁定 15 分钟；密码至少 10 位且包含 3 类字符；可配置强制定期修改密码。

## 3. 接口清单（一期）
### M01 IAM
| 方法 | 路径 | 说明 |
|---|---|---|
| POST | /auth/login、/auth/refresh、/auth/logout | |
| GET | /me | 当前用户、权限码、可访问的项目 |
| CRUD | /users、/roles | |
| PUT | /roles/{id}/permissions、/roles/{id}/data-scopes | |
| GET | /audit-logs | 游标分页 |

### M02 资产与语义
| 方法 | 路径 | 说明 |
|---|---|---|
| CRUD | /spaces | `GET /spaces/tree` 返回整棵树；`POST /spaces/{id}:move` |
| CRUD | /equipments | 列表支持 `keyword`（编码或名称）、`equipType`、`spaceId`（含子树）过滤；`POST /equipments:from-template` 按模板创建设备并生成点位骨架 |
| GET | /equipments/{id}/completeness | 与模板比对，列出缺失的必需点位 |
| CRUD | /points | 列表支持按 `keyword`（编码或名称）、`markers`（全部包含）、`semanticKey`、`equipType`、`spaceId`（含子树）、`gatewayId`、`writable` 过滤；大数据量使用服务端分页 |
| POST | /points:batch-import | 上传 Excel；**两阶段**：先返回校验报告，用户确认后再提交 `/points:batch-import-commit` |
| GET | /points:export | 导出 Excel |
| POST | /points/tag-suggestions | 对一批点位推荐语义标签 |
| PUT | /points/{id}/tags | 修改标签，自动重算 `semanticKey` 和 `brickClass` |
| GET | /tag-defs、/equip-templates、/units | 字典 |
| CRUD | /relations | 语义关系 |
| CRUD | /gateways、/channels、/field-devices | |
| GET | /gateways/{id}/config-status | 配置版本 vs 已生效版本 |
| POST | /gateways/{id}:discover | 发起设备发现 |
| GET/POST | /discovery-results、/discovery-results:adopt | 发现结果暂存与采纳 |

### M05 实时与历史
| 方法 | 路径 | 说明 |
|---|---|---|
| POST | /rt/values | 请求体 `{pointIds: [...]}`，最多 2000 个；返回 `[[pointId, ts, v, q]]` |
| POST | /ts/query | 见 3.1 |
| POST | /ts/export | 异步导出 CSV，返回任务 ID |

#### 3.1 历史曲线查询
```json
{
  "pointIds": ["100001", "100002"],
  "from": "2025-01-01T00:00:00Z",
  "to": "2025-01-08T00:00:00Z",
  "resolution": "AUTO",
  "agg": "AVG",
  "maxPoints": 2000
}
```
- `pointIds` 最多 50 个。
- `resolution`：`AUTO` / `RAW` / `1m` / `15m` / `1h` / `1d`。`AUTO` 按 domain-model 10.5 选择；指定的精度导致超过 `maxPoints` 时，自动升到更粗的精度，并在响应中说明实际使用的精度。
- `agg`：`AVG` / `MIN` / `MAX` / `FIRST` / `LAST`，只在使用降采样数据时生效。
- 响应：
```json
{
  "resolution": "15m",
  "series": [{"pointId": "100001", "unit": "degC", "data": [[1735689600000, 23.4, 0]]}]
}
```

### M06 控制（详见 control-safety.md）
| 方法 | 路径 | 说明 |
|---|---|---|
| POST | /control/commands:prepare | 预校验，返回校验结果，需要二次确认时同时返回 `confirmToken` |
| POST | /control/commands | 正式下发；需要二次确认的点位必须携带 `confirmToken` |
| GET | /control/commands | 指令记录 |
| GET | /control/commands/{id} | 指令详情与状态 |
| GET/PUT | /control/settings | 项目控制总开关等设置 |

### M07 告警
| 方法 | 路径 | 说明 |
|---|---|---|
| CRUD | /alarm-rules | `POST /alarm-rules/{id}:preview` 预览语义选择器匹配到的点位 |
| GET | /alarms/active | 当前活动告警 |
| GET | /alarms | 历史告警（游标分页） |
| POST | /alarms/{id}:ack、/alarms:batch-ack、/alarms/{id}:close | 支持填写处理说明 |
| CRUD | /notify-policies | 通知策略 |
| CRUD | /alarm-shelves | 告警屏蔽（检修期间按点位或设备屏蔽，到期自动解除） |

### M08 能耗
| 方法 | 路径 | 说明 |
|---|---|---|
| CRUD | /meters | 含倍率历史 `/meters/{id}/ratios`（只允许新增）、换表 `/meters/{id}/replacements` |
| GET | /meters/tree | 计量拓扑树 |
| CRUD | /energy-categories、/tenants、/allocations | |
| POST | /energy/query | 维度（项目/空间/分项/租户）、能源类型、时间粒度（时/日/月/年）、对比方式（同比/环比） |
| GET | /energy/settlements | 单表日结算，带质量和溯源 |
| POST | /energy/settlements/{id}:adjust | 人工修正，必须填写原因 |
| POST | /energy/recalc | 触发指定范围重算（异步任务） |
| GET | /energy/balance | 总分表平衡（损耗率） |
| GET | /energy/kpi | EUI、单位面积碳排放等指标 |

### M09 策略联动
| 方法 | 路径 | 说明 |
|---|---|---|
| CRUD | /schedules | 周计划 + 例外日（节假日） |
| CRUD | /calendars | 节假日日历 |
| CRUD | /scenes | 场景（一组按顺序执行的控制动作） |
| POST | /scenes/{id}:execute | 执行场景 |
| GET | /schedules/{id}/preview | 预览未来 7 天的执行计划 |

### M10 组态与空间
| 方法 | 路径 | 说明 |
|---|---|---|
| CRUD | /graphics | |
| POST | /graphics/{id}:publish | 发布草稿 |
| GET | /graphics/{id}/runtime?equipId= | 运行态内容；模板画面传入设备 ID，服务端解析语义键并返回具体点位 |
| CRUD | /symbols | 图元库 |
| POST | /files | 上传文件（平面图、图片），返回文件 ID |

### M11 报表、M12 运维、M13 AI
| 方法 | 路径 | 说明 |
|---|---|---|
| CRUD | /report-templates | |
| POST | /reports:generate | 异步生成 |
| GET | /reports | 已生成报表列表与下载地址 |
| GET | /ops/gateways | 网关状态总览 |
| GET | /ops/data-quality | 采集质量统计：在线率、超时点数、通讯失败点数 |
| GET | /ops/health | 各服务健康状态 |
| GET | /ai/anomalies | 能耗异常检测结果 |
| POST | /ai/anomalies/{id}:feedback | 用户反馈（确认异常 / 误报），用于改进模型 |

### 网关接口（mTLS）
| 方法 | 路径 | 说明 |
|---|---|---|
| GET | /gw-api/v1/config?version= | 网关身份由客户端证书确定，不接受参数指定网关 |

### AI 服务内部接口
M13 使用服务账号访问 `/api/v1` 中的只读接口，以及专用的写入接口 `/api/v1/internal/ai/*`（写入异常结果、预测结果）。内部接口只允许服务账号调用，不对前端开放。

## 4. 异步任务
导出、报表生成、能耗重算等耗时操作统一使用异步任务：
- 发起后返回 `202` 和 `{taskId}`。
- 查询：`GET /api/v1/tasks/{taskId}`，返回 `PENDING / RUNNING / SUCCESS / FAILED`、进度和结果（如下载地址）。
- 任务完成时通过 WebSocket 通知（`/user/queue/tasks`）。

## 5. WebSocket（STOMP）
### 5.1 连接
- 地址：`wss://{host}/ws`（原生 WebSocket，不使用 SockJS）。
- CONNECT 帧携带请求头：`Authorization: Bearer {token}`、`X-Project-Id`。
- 心跳：10 秒（客户端和服务端双向）。
- Token 过期：服务端发送 ERROR 帧并断开；客户端刷新 Token 后重连，并自动恢复订阅。

### 5.2 实时值订阅
**不为每个点位创建独立主题**（否则 2000 个点位对应 2000 个订阅）。改为“订阅集合”模式：

1. 客户端订阅接收队列：`SUBSCRIBE /user/queue/rt`
2. 客户端声明需要的点位：
```
SEND /app/rt.subscribe
{"viewId": "graphic-123", "pointIds": ["100001", "100002"]}
```
3. 服务端先推送这些点位的**当前快照**，之后只推送变化值。
4. 页面切换或不可见时：`SEND /app/rt.unsubscribe {"viewId": "graphic-123"}`

推送格式（服务端每 500 ms 合并一次）：
```json
{"t": "rt", "viewId": "graphic-123", "items": [["100001", 1735689600000, 23.6, 0]]}
```

限制：
- 每个视图最多 2000 个点位，每个连接最多 5 个视图，每个用户最多 5 个连接。
- 订阅时校验数据权限，无权访问的点位直接忽略并在回执中列出。
- 同一点位在 500 ms 内多次变化时，只推送最后一个值。

### 5.3 其他推送
| 目的地 | 内容 |
|---|---|
| `/user/queue/alarms` | 告警新增、状态变化（已按用户的数据权限过滤） |
| `/user/queue/cmd` | 当前用户发起的控制指令的状态变化 |
| `/user/queue/tasks` | 异步任务完成通知 |
| `/user/queue/system` | 系统通知（如网关离线、强制下线） |

### 5.4 前端重连策略
- 指数退避：1 秒、2 秒、4 秒……最长 30 秒，叠加随机抖动。
- 重连成功后自动重新发送所有视图的订阅；服务端会重新推送快照，前端以快照覆盖本地状态。
- 断线期间，页面上的值显示为“通讯中断”状态（灰色），不得继续显示旧值而不提示。
