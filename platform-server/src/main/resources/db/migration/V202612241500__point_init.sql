-- M02 标签体系与点位初始化（T12）：标签字典、Brick 映射、单位字典、点位。
--
-- 说明：
-- 1. tag_def / brick_mapping / unit_def 是全局字典（tag_def 的 project_id 为空表示内置），
--    已加入 bms.tenant.ignored-tables，由 SQL 显式过滤 project_id（内置 + 本项目自定义）。
-- 2. point.markers 使用 VARCHAR(64)[] 并建 GIN 索引，“包含全部标签”查询用 @>（domain-model 3.7）。
-- 3. 点位是配置类实体，删除一律软删除（domain-model 1.1、不变量 10）。
-- 4. 内置标签与单位来自 domain-model 3.3 / 3.4 / 7.4；Brick 映射示例来自 3.5。

CREATE TABLE tag_def (
    id          BIGINT      PRIMARY KEY,
    project_id  BIGINT,
    name        VARCHAR(64) NOT NULL,
    kind        VARCHAR(16) NOT NULL,
    tag_group   VARCHAR(32) NOT NULL,
    applies_to  VARCHAR(16)[] NOT NULL,
    label_zh    VARCHAR(64),
    description TEXT
);
CREATE UNIQUE INDEX ux_tag_def_name ON tag_def (COALESCE(project_id, 0), name);
CREATE INDEX ix_tag_def_project ON tag_def (project_id);

CREATE TABLE brick_mapping (
    id               BIGINT       PRIMARY KEY,
    entity_kind      VARCHAR(16)  NOT NULL,
    required_markers VARCHAR(64)[] NOT NULL,
    equip_type       VARCHAR(32),
    brick_class      VARCHAR(128) NOT NULL,
    priority         INT          NOT NULL DEFAULT 0
);
CREATE INDEX ix_brick_mapping_kind ON brick_mapping (entity_kind);

CREATE TABLE unit_def (
    code      VARCHAR(16) PRIMARY KEY,
    symbol    VARCHAR(16),
    quantity  VARCHAR(32),
    si_factor DOUBLE PRECISION NOT NULL DEFAULT 1,
    si_offset DOUBLE PRECISION NOT NULL DEFAULT 0
);

CREATE TABLE point (
    id             BIGINT       PRIMARY KEY,
    project_id     BIGINT       NOT NULL,
    code           VARCHAR(96)  NOT NULL,
    name           VARCHAR(128) NOT NULL,
    equip_id       BIGINT,
    space_id       BIGINT,
    source_type    VARCHAR(16)  NOT NULL,
    value_type     VARCHAR(16)  NOT NULL,
    field_device_id BIGINT,
    address        JSONB,
    expression     VARCHAR(512),
    transform      JSONB,
    unit           VARCHAR(16),
    precision      SMALLINT,
    valid_min      DOUBLE PRECISION,
    valid_max      DOUBLE PRECISION,
    enum_map       JSONB,
    acquire_mode   VARCHAR(16),
    poll_s         INT,
    store_deadband DOUBLE PRECISION,
    heartbeat_s    INT,
    writable       BOOLEAN      NOT NULL DEFAULT FALSE,
    write_policy   JSONB,
    markers        VARCHAR(64)[],
    tag_values     JSONB,
    semantic_key   VARCHAR(256),
    brick_class    VARCHAR(128),
    enabled        BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by     BIGINT,
    updated_by     BIGINT,
    version        INT          NOT NULL DEFAULT 0,
    deleted        BOOLEAN      NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX ux_point_project_code ON point (project_id, code) WHERE deleted = FALSE;
CREATE INDEX ix_point_equip ON point (project_id, equip_id);
CREATE INDEX ix_point_field_device ON point (project_id, field_device_id);
CREATE INDEX ix_point_space ON point (project_id, space_id);
CREATE INDEX ix_point_semantic_key ON point (project_id, semantic_key);
CREATE INDEX ix_point_markers ON point USING GIN (markers);

-- 标准点位标签（domain-model 3.3）：功能 / 物理量 / 介质 / 位置 / 修饰
INSERT INTO tag_def (id, project_id, name, kind, tag_group, applies_to, label_zh) VALUES
    (3001, NULL, 'sensor',      'MARKER', 'FUNCTION', '{POINT}', '测量值'),
    (3002, NULL, 'cmd',         'MARKER', 'FUNCTION', '{POINT}', '控制输出'),
    (3003, NULL, 'sp',          'MARKER', 'FUNCTION', '{POINT}', '设定值'),
    (3004, NULL, 'temp',        'MARKER', 'QUANTITY', '{POINT}', '温度'),
    (3005, NULL, 'humidity',    'MARKER', 'QUANTITY', '{POINT}', '湿度'),
    (3006, NULL, 'pressure',    'MARKER', 'QUANTITY', '{POINT}', '压力'),
    (3007, NULL, 'flow',        'MARKER', 'QUANTITY', '{POINT}', '流量'),
    (3008, NULL, 'power',       'MARKER', 'QUANTITY', '{POINT}', '功率'),
    (3009, NULL, 'energy',      'MARKER', 'QUANTITY', '{POINT}', '电能'),
    (3010, NULL, 'current',     'MARKER', 'QUANTITY', '{POINT}', '电流'),
    (3011, NULL, 'voltage',     'MARKER', 'QUANTITY', '{POINT}', '电压'),
    (3012, NULL, 'powerFactor', 'MARKER', 'QUANTITY', '{POINT}', '功率因数'),
    (3013, NULL, 'co2',         'MARKER', 'QUANTITY', '{POINT}', '二氧化碳浓度'),
    (3014, NULL, 'pm25',        'MARKER', 'QUANTITY', '{POINT}', 'PM2.5'),
    (3015, NULL, 'freq',        'MARKER', 'QUANTITY', '{POINT}', '频率'),
    (3016, NULL, 'speed',       'MARKER', 'QUANTITY', '{POINT}', '转速'),
    (3017, NULL, 'position',    'MARKER', 'QUANTITY', '{POINT}', '开度'),
    (3018, NULL, 'run',         'MARKER', 'QUANTITY', '{POINT}', '运行状态'),
    (3019, NULL, 'fault',       'MARKER', 'QUANTITY', '{POINT}', '故障状态'),
    (3020, NULL, 'enable',      'MARKER', 'QUANTITY', '{POINT}', '使能状态'),
    (3021, NULL, 'mode',        'MARKER', 'QUANTITY', '{POINT}', '模式'),
    (3022, NULL, 'occupied',    'MARKER', 'QUANTITY', '{POINT}', '占用状态'),
    (3023, NULL, 'lux',         'MARKER', 'QUANTITY', '{POINT}', '照度'),
    (3024, NULL, 'air',         'MARKER', 'SUBSTANCE', '{POINT}', '空气'),
    (3025, NULL, 'water',       'MARKER', 'SUBSTANCE', '{POINT}', '水'),
    (3026, NULL, 'chilled',     'MARKER', 'SUBSTANCE', '{POINT}', '冷冻水'),
    (3027, NULL, 'hot',         'MARKER', 'SUBSTANCE', '{POINT}', '热水'),
    (3028, NULL, 'condenser',   'MARKER', 'SUBSTANCE', '{POINT}', '冷却水'),
    (3029, NULL, 'elec',        'MARKER', 'SUBSTANCE', '{POINT}', '电'),
    (3030, NULL, 'gas',         'MARKER', 'SUBSTANCE', '{POINT}', '燃气'),
    (3031, NULL, 'steam',       'MARKER', 'SUBSTANCE', '{POINT}', '蒸汽'),
    (3032, NULL, 'refrig',      'MARKER', 'SUBSTANCE', '{POINT}', '制冷剂'),
    (3033, NULL, 'supply',      'MARKER', 'POSITION', '{POINT}', '送风/供水'),
    (3034, NULL, 'return',      'MARKER', 'POSITION', '{POINT}', '回风/回水'),
    (3035, NULL, 'discharge',   'MARKER', 'POSITION', '{POINT}', '出风'),
    (3036, NULL, 'mixed',       'MARKER', 'POSITION', '{POINT}', '混风'),
    (3037, NULL, 'outside',     'MARKER', 'POSITION', '{POINT}', '室外'),
    (3038, NULL, 'zone',        'MARKER', 'POSITION', '{POINT}', '区域'),
    (3039, NULL, 'exhaust',     'MARKER', 'POSITION', '{POINT}', '排风'),
    (3040, NULL, 'entering',    'MARKER', 'POSITION', '{POINT}', '进水'),
    (3041, NULL, 'leaving',     'MARKER', 'POSITION', '{POINT}', '出水'),
    (3042, NULL, 'differential','MARKER', 'MODIFIER', '{POINT}', '差值'),
    (3043, NULL, 'total',       'MARKER', 'MODIFIER', '{POINT}', '累计'),
    (3044, NULL, 'active',      'MARKER', 'MODIFIER', '{POINT}', '有功'),
    (3045, NULL, 'reactive',    'MARKER', 'MODIFIER', '{POINT}', '无功'),
    (3046, NULL, 'weather',     'MARKER', 'CUSTOM',   '{POINT}', '气象数据');

-- 设备类型标签（domain-model 3.4）
INSERT INTO tag_def (id, project_id, name, kind, tag_group, applies_to, label_zh) VALUES
    (3101, NULL, 'ahu',           'MARKER', 'EQUIP', '{EQUIP}', '空调箱'),
    (3102, NULL, 'doas',          'MARKER', 'EQUIP', '{EQUIP}', '新风机组'),
    (3103, NULL, 'fcu',           'MARKER', 'EQUIP', '{EQUIP}', '风机盘管'),
    (3104, NULL, 'vav',           'MARKER', 'EQUIP', '{EQUIP}', '变风量末端'),
    (3105, NULL, 'chiller',       'MARKER', 'EQUIP', '{EQUIP}', '冷机'),
    (3106, NULL, 'coolingTower',  'MARKER', 'EQUIP', '{EQUIP}', '冷却塔'),
    (3107, NULL, 'pump',          'MARKER', 'EQUIP', '{EQUIP}', '水泵'),
    (3108, NULL, 'boiler',        'MARKER', 'EQUIP', '{EQUIP}', '锅炉'),
    (3109, NULL, 'heatExchanger', 'MARKER', 'EQUIP', '{EQUIP}', '换热器'),
    (3110, NULL, 'fan',           'MARKER', 'EQUIP', '{EQUIP}', '风机'),
    (3111, NULL, 'waterTank',     'MARKER', 'EQUIP', '{EQUIP}', '水箱'),
    (3112, NULL, 'sumpPump',      'MARKER', 'EQUIP', '{EQUIP}', '污水泵'),
    (3113, NULL, 'elecPanel',     'MARKER', 'EQUIP', '{EQUIP}', '配电柜'),
    (3114, NULL, 'transformer',   'MARKER', 'EQUIP', '{EQUIP}', '变压器'),
    (3115, NULL, 'ups',           'MARKER', 'EQUIP', '{EQUIP}', 'UPS'),
    (3116, NULL, 'meter',         'MARKER', 'EQUIP', '{EQUIP}', '计量表'),
    (3117, NULL, 'lighting',      'MARKER', 'EQUIP', '{EQUIP}', '照明'),
    (3118, NULL, 'lightingCircuit','MARKER', 'EQUIP', '{EQUIP}', '照明回路'),
    (3119, NULL, 'elevator',      'MARKER', 'EQUIP', '{EQUIP}', '电梯'),
    (3120, NULL, 'envSensor',     'MARKER', 'EQUIP', '{EQUIP}', '环境传感器');

-- Brick 映射（domain-model 3.5 示例 + 常用设备类型）
INSERT INTO brick_mapping (id, entity_kind, required_markers, equip_type, brick_class, priority) VALUES
    (4001, 'POINT', '{supply,air,temp,sensor}',         NULL, 'Supply_Air_Temperature_Sensor',        100),
    (4002, 'POINT', '{return,air,temp,sensor}',         NULL, 'Return_Air_Temperature_Sensor',        100),
    (4003, 'POINT', '{supply,air,temp,sp}',             NULL, 'Supply_Air_Temperature_Setpoint',      100),
    (4004, 'POINT', '{supply,chilled,water,temp,sensor}', NULL, 'Chilled_Water_Supply_Temperature_Sensor', 120),
    (4005, 'POINT', '{elec,energy,active,total,sensor}', NULL, 'Active_Energy_Sensor',                 120),
    (4006, 'POINT', '{run,sensor}',                     'fan', 'Fan_Status',                           110),
    (4007, 'EQUIP', '{ahu}',           NULL, 'AHU',                100),
    (4008, 'EQUIP', '{doas}',          NULL, 'DOAS',               100),
    (4009, 'EQUIP', '{fcu}',           NULL, 'Fan_Coil_Unit',      100),
    (4010, 'EQUIP', '{vav}',           NULL, 'VAV',                100),
    (4011, 'EQUIP', '{chiller}',       NULL, 'Chiller',            100),
    (4012, 'EQUIP', '{coolingTower}',  NULL, 'Cooling_Tower',      100),
    (4013, 'EQUIP', '{pump}',          NULL, 'Pump',               100),
    (4014, 'EQUIP', '{boiler}',        NULL, 'Boiler',             100),
    (4015, 'EQUIP', '{heatExchanger}', NULL, 'Heat_Exchanger',     100),
    (4016, 'EQUIP', '{fan}',           NULL, 'Fan',                100),
    (4017, 'EQUIP', '{meter}',         NULL, 'Meter',              100);

-- 单位字典（domain-model 7.4）
INSERT INTO unit_def (code, symbol, quantity, si_factor, si_offset) VALUES
    ('degC',  '°C',  'temp',     1,     273.15),
    ('K',     'K',   'temp',     1,     0),
    ('pct',   '%',   'ratio',    0.01,  0),
    ('Pa',    'Pa',  'pressure', 1,     0),
    ('kPa',   'kPa', 'pressure', 1000,  0),
    ('MPa',   'MPa', 'pressure', 1000000, 0),
    ('m3',    'm³',  'volume',   1,     0),
    ('m3h',   'm³/h','flow',     1,     0),
    ('kWh',   'kWh', 'energy',   3600000, 0),
    ('kW',    'kW',  'power',    1000,  0),
    ('kvar',  'kvar','reactivePower', 1000, 0),
    ('A',     'A',   'current',  1,     0),
    ('V',     'V',   'voltage',  1,     0),
    ('Hz',    'Hz',  'freq',     1,     0),
    ('ppm',   'ppm', 'concentration', 1, 0),
    ('lux',   'lx',  'illuminance', 1,  0),
    ('s',     's',   'time',     1,     0),
    ('h',     'h',   'time',     3600,  0);

-- 资产模块权限码（api-design.md 第 2 节）
INSERT INTO iam_permission (id, code, module, resource, action, name) VALUES
    (2007, 'ast:point:read',  'ast', 'point', 'read',  '查看点位与字典'),
    (2008, 'ast:point:write', 'ast', 'point', 'write', '维护点位');
