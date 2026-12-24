# 领域模型与数据设计

> 版本：v1.0
> 依赖文档：`docs/architecture.md` v1.0
> 范围：语义标签体系、空间/设备/点位/采集/能耗模型、关系库表设计、TDengine 时序设计、Redis 实时数据结构、领域不变量
> 说明：本文档只定义模型和字段，不包含 DDL。DDL 由 Trae 按本文档生成 Flyway 迁移脚本。

---

## 0. 对 architecture.md 的补充修订

以下三点是细化设计后得出的修订，以本文档为准：

| # | 原描述 | 修订 | 理由 |
|---|---|---|---|
| A1 | M04 负责单位换算 | **原始值到工程量的换算在网关（M03）完成**。M04 负责校验、补充质量码和判定超时 | 三期的边缘规则需要直接使用工程量；网关同时可以做变化死区过滤，减少上行流量 |
| A2 | 降采样（1min/15min/1h/1d）由 TDengine 流计算生成 | 1min/15min/1h 由 TDengine 流计算生成；**1d 由应用按项目时区计算** | TDengine 的日窗口按 UTC 对齐，会导致中国项目的“日”从 08:00 开始，能耗日结算出错 |
| A3 | 能耗结算数据存 PostgreSQL | 细化为：**单表小时用量存 TDengine**（时序）；**日/月结算结果存 PostgreSQL**（可修正、可审计的业务数据） | 严格遵守“时序数据不进关系库”的约束，同时保证结算数据的事务性 |

---

## 1. 通用约定

### 1.1 字段约定（所有 PostgreSQL 业务表）

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | BIGINT | 雪花算法生成（MyBatis-Plus `ASSIGN_ID`），全局唯一，前端按字符串处理以避免精度丢失 |
| `project_id` | BIGINT | 除全局字典表和组织表外，**所有表必须带此字段**；由 MyBatis-Plus 多租户插件自动过滤 |
| `created_at` / `updated_at` | TIMESTAMPTZ | 统一存 UTC |
| `created_by` / `updated_by` | BIGINT | 操作用户 ID |
| `version` | INT | 乐观锁 |
| `deleted` | BOOLEAN | 配置类实体使用软删除；记录类表（审计、告警事件、指令）不允许删除 |

### 1.2 其他约定
- **枚举一律存字符串编码**（如 `ANALOG`），不存数字，以提高可读性和迁移安全性。
- **扩展配置使用 JSONB**。每个 JSONB 字段的结构必须在 `contracts/schemas/` 中有对应的 JSON Schema，写入前校验。
- **时间**：存储一律使用 UTC；展示和结算按 `project.timezone`（IANA 时区名，如 `Asia/Shanghai`）转换。
- **编码（code）与 ID**：`code` 是人可读的业务编码，项目内唯一，可以修改；系统内部引用一律使用 `id`。
- **命名**：表名使用 snake_case 单数形式（`point`，而不是 `points`）。

---

## 2. 领域总览

### 2.1 限界上下文

| 上下文 | 核心实体 | 归属模块 |
|---|---|---|
| 组织与权限 | Organization, Project, User, Role | M01 |
| 资产与语义 | Space, Equipment, Point, TagDef, EquipTemplate, Relation | M02 |
| 采集拓扑 | Gateway, Channel, FieldDevice | M02（配置）/ M03（执行） |
| 能耗计量 | Meter, RatioHistory, Replacement, Allocation, Settlement | M08 |
| 告警 | AlarmRule, AlarmEvent | M07 |
| 控制 | ControlCommand | M06 |
| 可视化 | Graphic | M10 |

### 2.2 核心实体关系

```mermaid
erDiagram
    ORGANIZATION ||--o{ PROJECT : owns
    PROJECT ||--o{ SPACE : contains
    SPACE ||--o{ SPACE : parent_of
    SPACE ||--o{ EQUIPMENT : locates
    EQUIPMENT ||--o{ POINT : has
    SPACE ||--o{ POINT : locates
    EQUIP_TEMPLATE ||--o{ EQUIPMENT : instantiates
    PROJECT ||--o{ GATEWAY : has
    GATEWAY ||--o{ CHANNEL : has
    CHANNEL ||--o{ FIELD_DEVICE : connects
    FIELD_DEVICE ||--o{ POINT : sources
    POINT ||--o| METER : measured_by
    METER ||--o{ METER : parent_of
    METER ||--o{ METER_RATIO_HISTORY : versions
    METER ||--o{ METER_ALLOCATION : allocates
    POINT ||--o{ ALARM_EVENT : raises
    POINT ||--o{ CONTROL_COMMAND : receives
```

### 2.3 关键建模原则：逻辑设备与通信设备分离

这是楼控领域最容易建错的地方，必须严格区分：

| 概念 | 含义 | 例子 |
|---|---|---|
| **Equipment（逻辑设备）** | 业务意义上的设备，承载语义 | 3 号空调箱 AHU-03、1 号冷机 |
| **FieldDevice（通信设备）** | 协议层面可寻址的设备 | BACnet 设备实例 1001 的 DDC 控制器、Modbus 从站 5 号电表 |

一台 DDC 控制器可能同时控制多台空调箱，一台空调箱的点位也可能来自多个控制器。**点位同时关联两者**：通过 `equip_id` 获得语义，通过 `field_device_id + address` 获得采集方式。

---

## 3. 语义标签体系

### 3.1 设计目标
让平台“理解”点位的含义，从而实现：
- 能耗分项自动归类
- 告警规则、故障诊断规则按语义批量适用（如“所有空调箱的送风温度”）
- 设备画面模板自动绑定点位
- AI 模型自动识别特征输入
- 跨项目对标

### 3.2 三层语义结构

| 层次 | 形式 | 示例 | 用途 |
|---|---|---|---|
| 标记标签（Marker） | 无值标签的集合 | `supply` `air` `temp` `sensor` | 组合查询、规则匹配 |
| 值标签（Value Tag） | 键值对 | `unit=°C`、`floorNo=3` | 补充属性 |
| Brick 类 | 单一类名 | `Supply_Air_Temperature_Sensor` | 对外互操作、导出 RDF（二期） |

标签命名参考 **Project Haystack 4**，使用 camelCase（如 `coolingTower`、`chilled`）；Brick 类由标签组合自动映射，不需要人工填写。

### 3.3 标准点位标签分组

一个点位的语义 = **位置 + 介质 + 物理量 + 功能**，每组最多选一个（物理量允许修饰词）。

| 分组 | 可选标签（一期内置） |
|---|---|
| 功能（必填） | `sensor`（测量值）、`cmd`（控制输出）、`sp`（设定值） |
| 物理量（必填） | `temp` `humidity` `pressure` `flow` `power` `energy` `current` `voltage` `powerFactor` `co2` `pm25` `freq` `speed` `position`（阀门/风阀开度）、`run`（运行状态）、`fault`、`enable`、`mode`、`occupied`、`lux` |
| 介质 | `air` `water` `chilled`+`water` `hot`+`water` `condenser`+`water` `elec` `gas` `steam` `refrig` |
| 位置 | `supply` `return` `discharge` `mixed` `outside` `zone` `exhaust` `entering` `leaving` |
| 修饰 | `differential`（压差）、`total`（累计）、`active`/`reactive`（有功/无功） |

### 3.4 设备类型标签（一期内置）

| 大类 | 设备标签 |
|---|---|
| 暖通空调 | `ahu`（空调箱）、`doas`（新风机组）、`fcu`（风机盘管）、`vav`、`chiller`、`coolingTower`、`pump`（配合 `chilled`/`condenser`/`hot` 区分水泵）、`boiler`、`heatExchanger`、`fan` |
| 给排水 | `waterTank`、`sumpPump` |
| 电气 | `elecPanel`（配电柜）、`transformer`、`ups` |
| 计量 | `meter`（配合 `elec`/`water`/`gas`/`chilled` 等区分表类型） |
| 照明 | `lighting`、`lightingCircuit` |
| 其他 | `elevator`、`envSensor`（环境传感器） |

### 3.5 语义键（semantic_key）
由标记标签按 **位置 → 介质 → 物理量 → 修饰 → 功能** 的固定顺序拼接，用 `-` 连接，由系统自动计算。

| 标记标签 | semantic_key | Brick 类 |
|---|---|---|
| supply, air, temp, sensor | `supply-air-temp-sensor` | Supply_Air_Temperature_Sensor |
| return, air, temp, sensor | `return-air-temp-sensor` | Return_Air_Temperature_Sensor |
| supply, air, temp, sp | `supply-air-temp-sp` | Supply_Air_Temperature_Setpoint |
| chilled, water, supply, temp, sensor | `supply-chilled-water-temp-sensor` | Chilled_Water_Supply_Temperature_Sensor |
| elec, active, energy, total, sensor | `elec-energy-active-total-sensor` | Active_Energy_Sensor |
| run, sensor（设备为 fan） | `run-sensor` | Fan_Status |

**规则引擎、画面模板和 AI 特征一律通过 `equip_type + semantic_key` 定位点位**，不依赖点位名称。

### 3.6 相关表

**`tag_def` 标签字典**（全局 + 项目自定义）

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT | |
| project_id | BIGINT | 为空表示系统内置 |
| name | VARCHAR(64) | 标签名，如 `supply` |
| kind | VARCHAR(16) | `MARKER` / `STR` / `NUMBER` / `BOOL` / `REF` |
| tag_group | VARCHAR(32) | `FUNCTION` / `QUANTITY` / `SUBSTANCE` / `POSITION` / `MODIFIER` / `EQUIP` / `CUSTOM` |
| applies_to | VARCHAR(16)[] | `POINT` / `EQUIP` / `SPACE` |
| label_zh | VARCHAR(64) | 中文名 |
| description | TEXT | |

**`brick_mapping` Brick 映射**

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT | |
| entity_kind | VARCHAR(16) | `POINT` / `EQUIP` / `SPACE` |
| required_markers | VARCHAR(64)[] | 必须同时具备的标签 |
| equip_type | VARCHAR(32) | 可选，仅在特定设备类型下生效 |
| brick_class | VARCHAR(128) | |
| priority | INT | 多条匹配时取标签最多、优先级最高的一条 |

**`equip_template` 设备模板**

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT | |
| project_id | BIGINT | 为空表示系统内置 |
| equip_type | VARCHAR(32) | 如 `ahu` |
| name | VARCHAR(128) | 如“定风量空调箱（标准）” |
| markers | VARCHAR(64)[] | 设备级标签 |
| point_specs | JSONB | 期望点位清单：每项包含 `semantic_key`、`value_type`、`unit`、`required`、`writable`、`display_name` |
| version | INT | |

模板的四个用途：创建设备时**自动生成点位骨架**、**检查点位完整性**（缺少必需点位时提示）、判断诊断规则是否适用、驱动设备画面模板。

**`tag_name_rule` 标签推荐规则**（一期基于规则，二期增加 LLM 推荐）

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT | |
| project_id | BIGINT | 为空表示内置 |
| pattern | VARCHAR(256) | 正则表达式，匹配点位名称或 BACnet 对象名，如 `(?i)(SAT\|送风温度)` |
| markers | VARCHAR(64)[] | 推荐的标签 |
| confidence | NUMERIC(3,2) | 0~1 |

> 推荐结果只作为建议，**必须由人工确认后才写入点位**。

### 3.7 标签存储方式
实体表上使用两个字段：
- `markers VARCHAR(64)[]`：建立 GIN 索引，支持“包含全部标签”查询。
- `tag_values JSONB`：值标签。

另外存储冗余的计算字段 `semantic_key` 和 `brick_class`，并建立普通索引。标签变更时由 M02 同步重算这两个字段。

---

## 4. 组织、项目与空间模型

### 4.1 `organization` 组织（集团）

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT | |
| code | VARCHAR(64) | 全局唯一 |
| name | VARCHAR(128) | |

### 4.2 `project` 项目

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT | |
| org_id | BIGINT | |
| code | VARCHAR(32) | 全局唯一，用于 MQTT 主题，只允许小写字母、数字和连字符 |
| name | VARCHAR(128) | |
| timezone | VARCHAR(64) | IANA 时区，默认 `Asia/Shanghai` |
| latitude / longitude | NUMERIC(9,6) | 用于获取气象数据 |
| climate_zone | VARCHAR(32) | `SEVERE_COLD` / `COLD` / `HSCW`（夏热冬冷）/ `HSWW`（夏热冬暖）/ `MILD`，用于能耗对标 |
| building_type | VARCHAR(32) | `OFFICE` / `COMMERCIAL` / `HOTEL` / `HOSPITAL` / `SCHOOL` / `DATACENTER` / `MIXED` |
| grid_region | VARCHAR(32) | 电网区域，用于选择碳排放因子 |
| gross_area_m2 | NUMERIC(12,2) | 总建筑面积 |
| status | VARCHAR(16) | `ACTIVE` / `DISABLED` |

### 4.3 `space` 空间（单表树）

层级：`SITE`（园区）→ `BUILDING`（楼栋）→ `FLOOR`（楼层）→ `ZONE`（区域）/ `ROOM`（房间）

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT | |
| project_id | BIGINT | |
| parent_id | BIGINT | 根节点为空 |
| type | VARCHAR(16) | 见上 |
| code | VARCHAR(64) | 项目内唯一，如 `B1`、`B1-F03` |
| name | VARCHAR(128) | |
| path | VARCHAR(512) | 物化路径，如 `/101/205/389/`，通过前缀匹配查询子树（不使用 ltree，以便兼容信创数据库） |
| depth | SMALLINT | |
| sort_no | INT | |
| area_m2 | NUMERIC(12,2) | 用于计算单位面积能耗（EUI） |
| usage_type | VARCHAR(32) | `OFFICE` / `RETAIL` / `PARKING` / `MECHANICAL` / `PUBLIC` 等 |
| floor_no | INT | 仅 `FLOOR` 类型；地下层为负数 |
| elevation_m | NUMERIC(8,2) | 层高基准，为 3D 预留 |
| plan_file_id | BIGINT | 楼层平面图文件（MinIO） |
| geometry | JSONB | 在所属平面图坐标系中的多边形，用于空间热力图 |
| bim_guid | VARCHAR(64) | 预留：BIM 构件 GUID |
| markers / tag_values | | 见 3.7 |

规则：
- 空间移动时，在同一事务中重算整棵子树的 `path`。
- 一期限制最大深度为 6。

---

## 5. 设备与关系模型

### 5.1 `equipment` 逻辑设备

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT | |
| project_id | BIGINT | |
| code | VARCHAR(64) | 项目内唯一，如 `B1-F03-AHU01` |
| name | VARCHAR(128) | |
| equip_type | VARCHAR(32) | 来自设备类型标签，如 `ahu` |
| template_id | BIGINT | 可为空 |
| space_id | BIGINT | 安装位置 |
| parent_id | BIGINT | 组成关系，如冷站下的冷机；禁止形成环 |
| vendor / model / serial_no | VARCHAR | 台账信息 |
| rated_power_kw | NUMERIC(10,2) | 额定功率，用于能耗诊断和 AI 分析 |
| install_date | DATE | |
| plan_x / plan_y | NUMERIC(10,2) | 在楼层平面图上的位置 |
| bim_guid | VARCHAR(64) | 预留 |
| markers / tag_values / brick_class | | 见 3.7 |

### 5.2 `entity_relation` 语义关系
只存储树结构以外的关系（参考 Brick 关系）。

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT | |
| project_id | BIGINT | |
| src_kind / src_id | VARCHAR(16) / BIGINT | 源实体 |
| rel_type | VARCHAR(32) | `FEEDS`（供给，如 AHU 送风给某区域、冷机供冷给某空调箱）、`SERVES`（服务于空间）、`CONTROLS` |
| dst_kind / dst_id | VARCHAR(16) / BIGINT | 目标实体 |

唯一约束：`(src_kind, src_id, rel_type, dst_kind, dst_id)`。

> `FEEDS` 关系是二期故障诊断和 AI 优化的基础（例如判断某区域过热是不是因为上游空调箱送风温度偏高）。一期就要支持录入。

---

## 6. 采集拓扑模型

### 6.1 `gateway` 采集网关

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT | |
| project_id | BIGINT | |
| code | VARCHAR(64) | 项目内唯一；同时作为 MQTT Client ID 和主题中的 `{gw}` |
| name | VARCHAR(128) | |
| space_id | BIGINT | 安装位置 |
| cert_fingerprint | VARCHAR(128) | 证书指纹，用于双向 TLS 认证绑定 |
| config_version | BIGINT | **网关下任何通道、通信设备或点位配置变化时加 1**，用于配置下发和一致性比对 |
| applied_config_version | BIGINT | 网关回报的已生效版本 |
| sw_version | VARCHAR(32) | 网关软件版本 |
| last_seen_at | TIMESTAMPTZ | 最后在线时间（低频落库；实时状态以 Redis 为准） |
| enabled | BOOLEAN | |

### 6.2 `channel` 通道（一条协议链路）

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT | |
| project_id | BIGINT | |
| gateway_id | BIGINT | |
| name | VARCHAR(128) | |
| protocol | VARCHAR(32) | `BACNET_IP` / `MODBUS_TCP` / `MODBUS_RTU` / `OPC_UA` / `DLT645` |
| params | JSONB | 按协议定义的 Schema。例如 BACnet：本地网卡、UDP 端口、BBMD；Modbus TCP：IP、端口；RTU：串口、波特率、校验位；以及通用的超时、重试次数、请求间隔 |
| enabled | BOOLEAN | |

### 6.3 `field_device` 通信设备

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT | |
| project_id | BIGINT | |
| channel_id | BIGINT | |
| name | VARCHAR(128) | |
| address | JSONB | 按协议定义。BACnet：设备实例号和网络地址；Modbus：从站号（TCP 场景含 IP）；DL/T645：表地址 |
| vendor / model | VARCHAR | 用于匹配厂商兼容性清单 |
| default_poll_s | INT | 默认采集周期 |
| enabled | BOOLEAN | |

---

## 7. 点位模型（核心）

### 7.1 `point` 点位

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT | 同时用于 TDengine 子表命名 |
| project_id | BIGINT | |
| code | VARCHAR(96) | 项目内唯一，推荐格式：`{楼栋}-{楼层}-{设备}-{语义缩写}`，如 `B1-F03-AHU01-SAT` |
| name | VARCHAR(128) | 显示名称 |
| equip_id | BIGINT | 所属逻辑设备；可为空（例如独立的环境传感器） |
| space_id | BIGINT | 所在空间；为空时继承设备的空间 |
| source_type | VARCHAR(16) | `FIELD`（现场采集）、`VIRTUAL`（计算点）、`MANUAL`（人工录入）、`EXTERNAL`（外部数据，如气象） |
| value_type | VARCHAR(16) | `ANALOG`（模拟量）、`DIGITAL`（开关量）、`ENUM`（多态）、`ACCUM`（累计量，如电度）。**创建后不可修改** |
| field_device_id | BIGINT | `FIELD` 类型必填 |
| address | JSONB | 协议地址。BACnet：对象类型、对象实例、属性（默认 Present_Value）；Modbus：功能码、寄存器地址、数据类型（int16/uint16/int32/uint32/float32/float64/bit）、字节序（ABCD/CDAB/BADC/DCBA）、位索引 |
| expression | VARCHAR(512) | `VIRTUAL` 类型的计算公式，用 `${pointId}` 引用其他点位；一期支持四则运算、min/max/avg/条件表达式 |
| transform | JSONB | 原始值到工程量的换算：`LINEAR`（倍率和偏移）或 `RANGE`（原始量程映射到工程量程）。**在网关端执行** |
| unit | VARCHAR(16) | 引用 `unit_def.code` |
| precision | SMALLINT | 显示小数位数 |
| valid_min / valid_max | DOUBLE | 有效范围，超出时标记 `OUT_OF_RANGE` 质量码 |
| enum_map | JSONB | `DIGITAL`/`ENUM` 的值和文本映射，如 0 对应“停止”、1 对应“运行” |
| acquire_mode | VARCHAR(16) | `POLL`（轮询）/ `COV`（变化订阅） |
| poll_s | INT | 为空时使用通信设备的默认值 |
| store_deadband | DOUBLE | 存储死区：变化小于此值时不上报（`ANALOG` 适用） |
| heartbeat_s | INT | 心跳周期，默认 900 秒：即使值不变，也按此周期强制上报一次，用于证明数据仍然有效 |
| writable | BOOLEAN | **控制白名单开关，默认 false** |
| write_policy | JSONB | 写点策略：允许范围、步长、BACnet 写优先级、是否需要二次确认、最小写入间隔、互锁条件。详见 `control-safety.md` |
| markers / tag_values / semantic_key / brick_class | | 见 3.7 |
| enabled | BOOLEAN | |

索引：
- `(project_id, code)` 唯一
- `(equip_id)`、`(field_device_id)`、`(space_id)`
- `markers` GIN 索引
- `(project_id, semantic_key)`

### 7.2 点位值类型与时序存储映射

| value_type | 值的含义 | TDengine 超级表 | 值的列类型 |
|---|---|---|---|
| ANALOG | 连续量 | `st_analog` | DOUBLE |
| DIGITAL | 0/1 | `st_digital` | INT |
| ENUM | 整数状态码 | `st_digital` | INT |
| ACCUM | 单调递增的累计读数（允许回零） | `st_accum` | DOUBLE |

### 7.3 质量码（quality）

使用 16 位位掩码，**0 表示正常**。

| 位 | 值 | 名称 | 含义 | 是否参与统计 |
|---|---|---|---|---|
| — | 0x0000 | GOOD | 正常 | 是 |
| 0 | 0x0001 | STALE | 超过 `2 × max(poll_s, heartbeat_s)` 未更新 | 否 |
| 1 | 0x0002 | COMM_FAIL | 与通信设备的通讯失败 | 否 |
| 2 | 0x0004 | OUT_OF_RANGE | 超出有效范围 | 否 |
| 3 | 0x0008 | BACKFILL | 断线恢复后补传的数据 | 是 |
| 4 | 0x0010 | ESTIMATED | 估算补齐的数据 | 是（结果标记为“含估算”） |
| 5 | 0x0020 | MANUAL | 人工录入或修正 | 是（结果标记为“含人工”） |
| 6 | 0x0040 | DEVICE_FAULT | 设备上报故障（如 BACnet Status_Flags 中的 fault 位） | 否 |
| 7 | 0x0080 | OVERRIDDEN | 设备处于手动覆盖状态（如 BACnet overridden 位） | 是 |
| 8 | 0x0100 | CONFIG_ERROR | 地址或数据类型配置错误 | 否 |

规则：由网关设置 COMM_FAIL、DEVICE_FAULT、OVERRIDDEN、CONFIG_ERROR、BACKFILL；由平台（M04）设置 STALE 和 OUT_OF_RANGE；由业务模块设置 ESTIMATED 和 MANUAL。

### 7.4 `unit_def` 单位字典（全局）

| 字段 | 类型 | 说明 |
|---|---|---|
| code | VARCHAR(16) | 主键，如 `degC`、`kW`、`kWh`、`m3`、`Pa`、`pct`、`ppm` |
| symbol | VARCHAR(16) | 显示符号，如 `°C`、`%` |
| quantity | VARCHAR(32) | 对应的物理量，如 `temp`、`power` |
| si_factor / si_offset | DOUBLE | 换算为同类物理量基准单位的系数，用于跨项目对标时统一单位 |

### 7.5 外部数据作为点位
室外温湿度、太阳辐射等气象数据，以 `EXTERNAL` 类型点位接入（标签如 `outside air temp sensor weather`）。这样 AI 负荷预测和能耗对标使用的气象数据与普通点位完全一致，无需额外的数据通道。

---

## 8. 能耗计量模型

> 计算规则（差值算法、回零与换表处理、补齐策略、分摊公式）详见后续的 `energy-calculation.md`。本节只定义数据结构。

### 8.1 `meter` 计量表

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT | |
| project_id | BIGINT | |
| code / name | VARCHAR | |
| meter_kind | VARCHAR(16) | `PHYSICAL`（实体表）/ `VIRTUAL`（虚拟表） |
| point_id | BIGINT | `PHYSICAL` 类型必填，必须是 `ACCUM` 类型的点位，且一个点位只能绑定一个表 |
| formula | VARCHAR(512) | `VIRTUAL` 类型的公式，引用其他表，如 `${M101} - ${M102}` |
| energy_type | VARCHAR(16) | `ELEC` / `WATER` / `GAS` / `COOLING` / `HEATING` / `STEAM` |
| unit | VARCHAR(16) | 计量单位，如 `kWh` |
| parent_id | BIGINT | 计量拓扑中的上级表，用于计算总分表差（线损或漏损） |
| category_code | VARCHAR(16) | 分项编码，引用 `energy_category` |
| is_billing | BOOLEAN | 是否为结算表 |
| rollover_value | DOUBLE | 表计满量程值，读数超过后回零；用于回零识别 |

### 8.2 `meter_ratio_history` 倍率历史

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT | |
| project_id | BIGINT | |
| meter_id | BIGINT | |
| ct_ratio / pt_ratio | NUMERIC(12,4) | 电流和电压互感器变比 |
| multiplier | NUMERIC(12,4) | 综合倍率（一般为 CT × PT，也可用于非电表的系数） |
| effective_from | TIMESTAMPTZ | 生效开始时间 |
| effective_to | TIMESTAMPTZ | 生效结束时间，为空表示当前生效 |
| reason / operator_id | | 变更原因和操作人 |

规则：同一个表的生效区间不允许重叠；修改倍率只能新增记录，不能覆盖历史记录。

### 8.3 `meter_replacement` 换表记录

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT | |
| project_id | BIGINT | |
| meter_id | BIGINT | |
| replaced_at | TIMESTAMPTZ | 换表时间 |
| old_final_reading | DOUBLE | 旧表最终读数 |
| new_initial_reading | DOUBLE | 新表初始读数 |
| operator_id / remark | | |

### 8.4 分项、租户与分摊

**`energy_category` 分项编码树**

内置国家能耗监测导则的分项：A 照明插座用电、B 空调用电、C 动力用电、D 特殊用电，以及它们的二级分项。项目可以在此基础上扩展。

| 字段 | 类型 | 说明 |
|---|---|---|
| code | VARCHAR(16) | 如 `B`、`B1` |
| project_id | BIGINT | 为空表示内置 |
| parent_code | VARCHAR(16) | |
| name | VARCHAR(64) | |
| energy_type | VARCHAR(16) | |

**`tenant` 租户** 和 **`tenant_space` 租户空间关系**：用于分户计量。

**`meter_allocation` 分摊规则**

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT | |
| project_id | BIGINT | |
| meter_id | BIGINT | |
| target_kind | VARCHAR(16) | `SPACE` / `TENANT` / `CATEGORY` |
| target_id | VARCHAR(32) | 空间 ID、租户 ID 或分项编码 |
| coefficient | NUMERIC(6,4) | 分摊系数 |
| effective_from / effective_to | TIMESTAMPTZ | 生效区间 |

规则：同一个表在同一时间、同一种 `target_kind` 下的系数总和必须等于 1。

### 8.5 碳排放因子 `carbon_factor`（全局 + 项目覆盖）

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT | |
| project_id | BIGINT | 为空表示全局默认值 |
| energy_type | VARCHAR(16) | |
| grid_region | VARCHAR(32) | 电力适用 |
| year | INT | |
| factor | NUMERIC(10,6) | 排放系数 |
| unit | VARCHAR(32) | 如 `kgCO2/kWh` |
| source | VARCHAR(256) | 数据来源（文件名称或文号） |

### 8.6 能耗数据分层存储

| 层次 | 存储 | 内容 | 说明 |
|---|---|---|---|
| 原始读数 | TDengine `st_accum` | 累计读数 | 采集数据 |
| 15 分钟 / 小时读数 | TDengine 降采样表 | 每个窗口的第一个值、最后一个值、最小值、最大值、有效点数 | 流计算生成 |
| 单表小时用量 | TDengine `st_energy_1h` | 已处理倍率、回零和换表后的小时用量 | M08 计算写入，属于时序数据 |
| 单表日结算 | PostgreSQL `energy_settlement_daily` | 日用量 + 数据质量 + 计算溯源 | 业务结算数据，可人工修正 |
| 维度日汇总 | PostgreSQL `energy_summary_daily` | 按空间、分项、租户汇总的用量和碳排放 | 看板和报表直接查询 |
| 月度 | 从日结算表聚合 | | 可以按需生成物化视图 |

**`energy_settlement_daily` 单表日结算**

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT | |
| project_id | BIGINT | |
| meter_id | BIGINT | |
| stat_date | DATE | **项目所在时区**的日期 |
| usage | NUMERIC(18,4) | 日用量（已乘倍率） |
| quality | VARCHAR(16) | `COMPLETE`（完整）/ `ESTIMATED`（含估算）/ `MANUAL`（含人工）/ `INCOMPLETE`（数据不足） |
| valid_ratio | NUMERIC(5,4) | 当天有效数据比例 |
| trace | JSONB | 计算溯源：起止读数、使用的倍率版本 ID、换表记录 ID、补齐的时间段和方法 |
| calc_version | INT | 每次重算加 1 |
| adjusted | BOOLEAN | 是否被人工修正过 |
| adjust_reason / adjusted_by | | 修正原因和操作人 |

唯一约束：`(meter_id, stat_date)`。

**`energy_summary_daily` 维度日汇总**

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT | |
| project_id | BIGINT | |
| stat_date | DATE | |
| dim_kind | VARCHAR(16) | `PROJECT` / `SPACE` / `CATEGORY` / `TENANT` |
| dim_id | VARCHAR(32) | |
| energy_type | VARCHAR(16) | |
| usage | NUMERIC(18,4) | |
| carbon_kg | NUMERIC(18,4) | |
| quality | VARCHAR(16) | 取参与汇总的各表中最差的质量等级 |

唯一约束：`(project_id, stat_date, dim_kind, dim_id, energy_type)`。

---

## 9. 告警、控制与可视化的业务记录

> 以下为模型概要，详细的状态机和规则在对应模块文档中定义。

### 9.1 `alarm_rule` 告警规则

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT | |
| project_id | BIGINT | |
| name | VARCHAR(128) | |
| scope_kind | VARCHAR(16) | `POINT`（指定点位）/ `SELECTOR`（**语义选择器**） |
| point_id | BIGINT | `POINT` 时必填 |
| selector | JSONB | `SELECTOR` 时必填：设备类型、标签条件和空间子树。例如“B1 楼栋所有空调箱的送风温度传感器” |
| rule_type | VARCHAR(16) | `HIGH` / `LOW` / `STATE` / `COMM` / `ROC`（变化率） |
| params | JSONB | 阈值、死区、持续时间等 |
| level | SMALLINT | 1 紧急、2 重要、3 一般、4 提示 |
| notify_policy_id | BIGINT | 通知策略 |
| enabled | BOOLEAN | |

> **语义选择器是本平台的关键能力**：一条规则就能覆盖所有同类点位，新增设备时自动生效，无需逐点配置。

### 9.2 `alarm_event` 告警事件

主要字段：`id`、`project_id`、`rule_id`、`point_id`、`equip_id`、`level`、`status`（`ACTIVE_UNACK` 活动未确认 / `ACTIVE_ACK` 活动已确认 / `CLEARED_UNACK` 已恢复未确认 / `CLOSED` 已关闭）、`trigger_value`、`triggered_at`、`cleared_at`、`acked_at`、`acked_by`、`closed_at`、`suppressed_by`（被哪个父告警抑制）、`occurrence_count`（合并计数）、`source`（`RULE` / `AI`）。

- 按月分区，以支撑大量历史记录。
- 告警事件有完整的生命周期，属于业务记录，存储在 PostgreSQL；它不是时序数据。

### 9.3 `control_command` 控制指令

主要字段：`id`（同时作为 MQTT 指令 ID）、`project_id`、`point_id`、`target_value`、`source`（`UI` / `SCHEDULE` / `SCENE` / `RULE` / `AI` / `API`）、`requested_by`、`status`（`PENDING` / `REJECTED` / `SENT` / `SUCCESS` / `FAILED` / `TIMEOUT`）、`reject_reason`、`sent_at`、`acked_at`、`readback_value`、`expire_at`、`trace_id`。

按月分区，**禁止修改和删除**（状态流转除外）。

### 9.4 `graphic` 组态画面

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT | |
| project_id | BIGINT | |
| name | VARCHAR(128) | |
| kind | VARCHAR(16) | `EQUIP_TEMPLATE`（设备模板画面）/ `CUSTOM`（自定义画面）/ `FLOOR_PLAN`（平面图画面） |
| equip_type | VARCHAR(32) | 模板画面所适用的设备类型 |
| draft_content | JSONB | 草稿内容 |
| published_content | JSONB | 已发布内容（运行态只读取这个字段） |
| published_version | INT | 发布版本号 |

点位绑定方式：
- 自定义画面：直接绑定 `point_id`。
- 模板画面：绑定 `semantic_key`，运行时根据当前设备解析出具体点位。**同类设备共用一个画面**，例如 200 台空调箱只需做 1 张画面。

### 9.5 IAM 相关表（概要）
`user`、`role`、`permission`、`user_role`、`role_permission`、`role_data_scope`（数据权限：项目 + 空间子树）、`api_key`（二期）、`audit_log`（按月分区，只允许新增）。

---

## 10. 时序存储设计（TDengine）

### 10.1 数据库划分

| 数据库 | 内容 | 保留期 | 时间精度 | 说明 |
|---|---|---|---|---|
| `bms_raw` | 原始数据 | 730 天 | 毫秒 | 文件分片周期建议 10 天 |
| `bms_agg` | 降采样数据、能耗小时用量 | 永久（使用 TDengine 支持的最大保留期） | 毫秒 | |

一期所有项目共用这两个数据库，通过 `project_id` 标签区分。对于集群版中的超大项目，可以配置为每个项目使用独立的数据库。这一点由 `TimeSeriesRepository` 屏蔽，业务代码不感知。

### 10.2 原始数据超级表

| 超级表 | 数据列 | 标签 |
|---|---|---|
| `st_analog` | `ts` TIMESTAMP（设备侧时间）、`val` DOUBLE、`q` SMALLINT、`rts` TIMESTAMP（平台接收时间） | `project_id` BIGINT、`point_id` BIGINT、`gateway_id` BIGINT |
| `st_digital` | `ts`、`val` INT、`q`、`rts` | 同上 |
| `st_accum` | `ts`、`val` DOUBLE、`q`、`rts` | 同上 |

- **子表命名**：`t_{point_id}`。因为点位的值类型不可修改，所以每个点位只会对应一个超级表。
- **标签保持精简**：只放不会变化的字段。设备、空间、语义等可能变化的属性一律从 PostgreSQL 查询，不写入 TDengine 标签。
- **建表时机**：点位第一次写入时自动创建子表（使用 TDengine 的自动建表写入语法）。
- 保存 `rts` 的目的是分析数据延迟和补传情况。

### 10.3 降采样超级表

| 超级表 | 窗口 | 数据列 | 生成方式 |
|---|---|---|---|
| `st_analog_1m` / `_15m` / `_1h` | 1 分钟 / 15 分钟 / 1 小时 | `avg`、`min`、`max`、`first`、`last`、`cnt`（有效点数） | TDengine 流计算，按子表分组，只统计参与统计的质量码 |
| `st_analog_1d` | 项目时区的自然日 | 同上 | 应用定时任务基于 `_1h` 计算（修订 A2） |
| `st_digital_15m` / `_1h` | 15 分钟 / 1 小时 | `last`、`on_ratio`（取值为 1 的时间占比）、`changes`（变化次数） | 一期只生成 `last` 和 `changes`；`on_ratio`（运行时长统计）由应用计算 |
| `st_accum_15m` / `_1h` | 15 分钟 / 1 小时 | `first`、`last`、`min`、`max`、`cnt` | TDengine 流计算 |
| `st_energy_1h` | 1 小时 | `usage` DOUBLE、`q` SMALLINT | M08 计算后写入；标签为 `project_id`、`meter_id` |

> 说明：小时窗口与项目时区的整点对齐的前提是项目时区与 UTC 的偏移为整小时。中国项目满足这个前提；半小时时区的项目需要改用 15 分钟数据计算日数据。

### 10.4 迟到数据与重算
断线补传的数据可能晚于流计算的处理窗口到达，导致降采样结果不准确。处理方式：
1. 流计算设置合理的水位线（watermark，建议 5 分钟）。
2. M04 发现补传数据（质量码带 BACKFILL）时，记录受影响的“点位 + 时间段”到 **重算队列**。
3. 定时任务对重算队列中的时间段重新计算降采样结果并覆盖写入，同时触发相关能耗结算重算（`calc_version` 加 1）。

### 10.5 查询时自动选择数据精度
`TimeSeriesRepository` 根据查询时间范围自动选择数据源，目标是每条曲线返回 2000 个数据点以内：

| 查询时间范围 | 数据源 |
|---|---|
| ≤ 6 小时 | 原始数据 |
| ≤ 3 天 | 1 分钟 |
| ≤ 31 天 | 15 分钟 |
| ≤ 1 年 | 1 小时 |
| > 1 年 | 1 天 |

调用方可以指定精度，但必须受最大返回点数的限制。

### 10.6 容量估算（5 万点）
- 按“变化上报 + 存储死区 + 15 分钟心跳”的策略，平均每点约每 10 秒写入一行，相当于每秒 5000 行、每天约 4.3 亿行。
- TDengine 对这类数据的压缩后存储空间约为每行 3~5 字节，2 年原始数据约 1~1.6 TB。
- 这与架构文档中 TDengine 2 TB 以上 SSD 的配置一致；实际数值需要压测校准。

---

## 11. 实时快照与事件（Redis）

| 键 | 类型 | 内容 | 写入方 | 读取方 |
|---|---|---|---|---|
| `rt:pt:{pointId}` | String（JSON） | `v` 值、`ts` 设备时间、`q` 质量码、`rts` 接收时间 | M04 | M05、M06、M07、M09 |
| `rt:gw:{gatewayId}` | Hash | `status`、`lastSeen`、`appliedCfgVer`、各通道状态 | M04（来自网关状态主题） | M12 |
| `ev:pt:{projectId}` | Stream | 点位变化事件：`pointId`、`v`、`ts`、`q`、`prev`（上一个值） | M04 | 消费者组 `alarm`（M07）、`push`（M05） |
| `ev:cmd:{projectId}` | Stream | 指令状态变化事件 | M06 | 消费者组 `push`（M05） |
| `lock:cmd:{pointId}` | String（带过期时间） | 写点互斥锁 | M06 | M06 |

规则：
- 实时快照**不设置过期时间**；由 M04 的定时扫描任务判断超时，并设置 STALE 质量码。
- 批量读取实时值使用 MGET，每批不超过 2000 个键。
- 事件流使用近似长度限制，建议上限为 100 万条。
- Redis 数据可以完全丢失：重启后实时快照由下一轮上报自动恢复，不影响历史数据的正确性。

---

## 12. 数据存储归属总表

所有新增的数据类型都必须先在这里确定存储位置，再进行开发。

| 数据 | 存储位置 | 判断依据 |
|---|---|---|
| 点位原始值和降采样值 | TDengine | 时序数据 |
| 单表小时能耗用量 | TDengine | 时序数据 |
| 实时最新值 | Redis | 高频读取，可以丢失后重建 |
| 空间、设备、点位、标签、网关等配置 | PostgreSQL | 元数据 |
| 能耗日/月结算、维度汇总 | PostgreSQL | 业务结算数据，需要修正、审计和事务 |
| 告警事件、控制指令、审计日志 | PostgreSQL（按月分区） | 带生命周期的业务记录 |
| 组态画面、规则配置 | PostgreSQL（JSONB） | 配置数据 |
| 平面图、图片、BIM 模型、报表文件 | MinIO | 文件 |
| AI 预测曲线 | TDengine（独立超级表，二期设计） | 时序数据 |
| AI 诊断结论 | PostgreSQL | 业务记录 |

**判断规则：凡是“按时间戳连续产生的数值序列”，一律存入 TDengine，不得写入 PostgreSQL。**

---

## 13. 领域不变量

以下规则必须在服务层实现，并且每条规则都必须有对应的单元测试：

1. 点位创建后，`value_type` 不允许修改。
2. `FIELD` 类型的点位必须设置 `field_device_id` 和 `address`；`VIRTUAL` 类型的点位必须设置 `expression`，且计算点之间的引用不允许形成环。
3. `writable = false` 的点位不能创建任何控制指令，包括系统管理员。
4. 只有 `ACCUM` 类型的点位才能绑定到 `PHYSICAL` 类型的计量表，并且一个点位只能绑定一个表。
5. 计量表拓扑（`parent_id`）、空间树、设备组成关系都不允许形成环。
6. 同一个表的倍率历史生效区间不能重叠；修改倍率只能新增记录。
7. 同一个表在同一时间、同一种分摊维度下，分摊系数总和必须等于 1。
8. 跨实体引用必须属于同一个 `project_id`。
9. 对网关下的通道、通信设备或点位做任何配置变更，都必须让该网关的 `config_version` 加 1。
10. 有历史数据的点位不能被物理删除，只能停用或软删除。
11. 标签变更后，必须在同一事务中重新计算 `semantic_key` 和 `brick_class`。
12. 已被人工修正的能耗日结算，在系统自动重算时不得被覆盖，只能生成待审核的差异记录。
