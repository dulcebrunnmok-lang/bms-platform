-- H2（MODE=PostgreSQL）集成测试用的资产表结构，与 V202612241400__asset_init.sql 保持一致；
-- 不包含 PostgreSQL 专有的 GIN 索引与所有权限制。

DROP TABLE IF EXISTS point_import_batch;
DROP TABLE IF EXISTS tag_name_rule;
DROP TABLE IF EXISTS gateway_config_notification;
DROP TABLE IF EXISTS discovery_result;
DROP TABLE IF EXISTS discovery_request;
DROP TABLE IF EXISTS field_device;
DROP TABLE IF EXISTS channel;
DROP TABLE IF EXISTS gateway;
DROP TABLE IF EXISTS equip_template;
DROP TABLE IF EXISTS point;
DROP TABLE IF EXISTS unit_def;
DROP TABLE IF EXISTS brick_mapping;
DROP TABLE IF EXISTS tag_def;
DROP TABLE IF EXISTS entity_relation;
DROP TABLE IF EXISTS equipment;
DROP TABLE IF EXISTS space;
DROP TABLE IF EXISTS project;

CREATE TABLE project (
    id            BIGINT       PRIMARY KEY,
    org_id        BIGINT,
    code          VARCHAR(32)  NOT NULL,
    name          VARCHAR(128) NOT NULL,
    timezone      VARCHAR(64),
    latitude      NUMERIC(9, 6),
    longitude     NUMERIC(9, 6),
    climate_zone  VARCHAR(32),
    building_type VARCHAR(32),
    grid_region   VARCHAR(32),
    gross_area_m2 NUMERIC(12, 2),
    status        VARCHAR(16),
    created_at    TIMESTAMP WITH TIME ZONE,
    updated_at    TIMESTAMP WITH TIME ZONE,
    created_by    BIGINT,
    updated_by    BIGINT,
    version       INT
);

CREATE TABLE space (
    id           BIGINT       PRIMARY KEY,
    project_id   BIGINT       NOT NULL,
    parent_id    BIGINT,
    type         VARCHAR(16)  NOT NULL,
    code         VARCHAR(64)  NOT NULL,
    name         VARCHAR(128) NOT NULL,
    path         VARCHAR(512) NOT NULL,
    depth        SMALLINT     NOT NULL,
    sort_no      INT,
    area_m2      NUMERIC(12, 2),
    usage_type   VARCHAR(32),
    floor_no     INT,
    elevation_m  NUMERIC(8, 2),
    plan_file_id BIGINT,
    geometry     JSONB,
    bim_guid     VARCHAR(64),
    markers      VARCHAR(64) ARRAY,
    tag_values   JSONB,
    created_at   TIMESTAMP WITH TIME ZONE,
    updated_at   TIMESTAMP WITH TIME ZONE,
    created_by   BIGINT,
    updated_by   BIGINT,
    version      INT          NOT NULL DEFAULT 0,
    deleted      BOOLEAN      NOT NULL DEFAULT FALSE
);

CREATE TABLE equipment (
    id             BIGINT       PRIMARY KEY,
    project_id     BIGINT       NOT NULL,
    code           VARCHAR(64)  NOT NULL,
    name           VARCHAR(128) NOT NULL,
    equip_type     VARCHAR(32)  NOT NULL,
    template_id    BIGINT,
    space_id       BIGINT       NOT NULL,
    parent_id      BIGINT,
    vendor         VARCHAR(64),
    model          VARCHAR(64),
    serial_no      VARCHAR(64),
    rated_power_kw NUMERIC(10, 2),
    install_date   DATE,
    plan_x         NUMERIC(10, 2),
    plan_y         NUMERIC(10, 2),
    bim_guid       VARCHAR(64),
    markers        VARCHAR(64) ARRAY,
    tag_values     JSONB,
    brick_class    VARCHAR(128),
    created_at     TIMESTAMP WITH TIME ZONE,
    updated_at     TIMESTAMP WITH TIME ZONE,
    created_by     BIGINT,
    updated_by     BIGINT,
    version        INT          NOT NULL DEFAULT 0,
    deleted        BOOLEAN      NOT NULL DEFAULT FALSE
);

CREATE TABLE entity_relation (
    id         BIGINT      PRIMARY KEY,
    project_id BIGINT      NOT NULL,
    src_kind   VARCHAR(16) NOT NULL,
    src_id     BIGINT      NOT NULL,
    rel_type   VARCHAR(32) NOT NULL,
    dst_kind   VARCHAR(16) NOT NULL,
    dst_id     BIGINT      NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE,
    created_by BIGINT
);

CREATE TABLE tag_def (
    id          BIGINT      PRIMARY KEY,
    project_id  BIGINT,
    name        VARCHAR(64) NOT NULL,
    kind        VARCHAR(16) NOT NULL,
    tag_group   VARCHAR(32) NOT NULL,
    applies_to  VARCHAR(16) ARRAY,
    label_zh    VARCHAR(64),
    description VARCHAR(4000)
);

CREATE TABLE brick_mapping (
    id               BIGINT       PRIMARY KEY,
    entity_kind      VARCHAR(16)  NOT NULL,
    required_markers VARCHAR(64) ARRAY,
    equip_type       VARCHAR(32),
    brick_class      VARCHAR(128) NOT NULL,
    priority         INT          NOT NULL DEFAULT 0
);

CREATE TABLE unit_def (
    code      VARCHAR(16) PRIMARY KEY,
    symbol    VARCHAR(16),
    quantity  VARCHAR(32),
    si_factor DOUBLE PRECISION,
    si_offset DOUBLE PRECISION
);

CREATE TABLE point (
    id              BIGINT       PRIMARY KEY,
    project_id      BIGINT       NOT NULL,
    code            VARCHAR(96)  NOT NULL,
    name            VARCHAR(128) NOT NULL,
    equip_id        BIGINT,
    space_id        BIGINT,
    source_type     VARCHAR(16)  NOT NULL,
    value_type      VARCHAR(16)  NOT NULL,
    field_device_id BIGINT,
    address         JSONB,
    expression      VARCHAR(512),
    transform       JSONB,
    unit            VARCHAR(16),
    precision       SMALLINT,
    valid_min       DOUBLE PRECISION,
    valid_max       DOUBLE PRECISION,
    enum_map        JSONB,
    acquire_mode    VARCHAR(16),
    poll_s          INT,
    store_deadband  DOUBLE PRECISION,
    heartbeat_s     INT,
    writable        BOOLEAN      NOT NULL DEFAULT FALSE,
    write_policy    JSONB,
    markers         VARCHAR(64) ARRAY,
    tag_values      JSONB,
    semantic_key    VARCHAR(256),
    brick_class     VARCHAR(128),
    enabled         BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMP WITH TIME ZONE,
    updated_at      TIMESTAMP WITH TIME ZONE,
    created_by      BIGINT,
    updated_by      BIGINT,
    version         INT          NOT NULL DEFAULT 0,
    deleted         BOOLEAN      NOT NULL DEFAULT FALSE
);

-- 采集拓扑（T14）
CREATE TABLE gateway (
    id                     BIGINT       PRIMARY KEY,
    project_id             BIGINT       NOT NULL,
    code                   VARCHAR(32)  NOT NULL,
    name                   VARCHAR(128) NOT NULL,
    space_id               BIGINT,
    cert_fingerprint       VARCHAR(128),
    config_version         BIGINT       NOT NULL DEFAULT 1,
    applied_config_version BIGINT,
    sw_version             VARCHAR(32),
    last_seen_at           TIMESTAMP WITH TIME ZONE,
    enabled                BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at             TIMESTAMP WITH TIME ZONE,
    updated_at             TIMESTAMP WITH TIME ZONE,
    created_by             BIGINT,
    updated_by             BIGINT,
    version                INT          NOT NULL DEFAULT 0,
    deleted                BOOLEAN      NOT NULL DEFAULT FALSE
);

CREATE TABLE channel (
    id         BIGINT       PRIMARY KEY,
    project_id BIGINT       NOT NULL,
    gateway_id BIGINT       NOT NULL,
    name       VARCHAR(128) NOT NULL,
    protocol   VARCHAR(32)  NOT NULL,
    params     JSONB        NOT NULL,
    enabled    BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE,
    updated_at TIMESTAMP WITH TIME ZONE,
    created_by BIGINT,
    updated_by BIGINT,
    version    INT          NOT NULL DEFAULT 0,
    deleted    BOOLEAN      NOT NULL DEFAULT FALSE
);

CREATE TABLE field_device (
    id             BIGINT       PRIMARY KEY,
    project_id     BIGINT       NOT NULL,
    channel_id     BIGINT       NOT NULL,
    name           VARCHAR(128) NOT NULL,
    address        JSONB        NOT NULL,
    vendor         VARCHAR(64),
    model          VARCHAR(64),
    default_poll_s INT,
    enabled        BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at     TIMESTAMP WITH TIME ZONE,
    updated_at     TIMESTAMP WITH TIME ZONE,
    created_by     BIGINT,
    updated_by     BIGINT,
    version        INT          NOT NULL DEFAULT 0,
    deleted        BOOLEAN      NOT NULL DEFAULT FALSE
);

CREATE TABLE discovery_request (
    id         BIGINT      PRIMARY KEY,
    project_id BIGINT      NOT NULL,
    gateway_id BIGINT      NOT NULL,
    channel_id BIGINT      NOT NULL,
    req_id     VARCHAR(64) NOT NULL,
    kind       VARCHAR(16) NOT NULL,
    params     JSONB,
    status     VARCHAR(16) NOT NULL DEFAULT 'REQUESTED',
    created_at TIMESTAMP WITH TIME ZONE
);

CREATE TABLE discovery_result (
    id              BIGINT       PRIMARY KEY,
    project_id      BIGINT       NOT NULL,
    gateway_id      BIGINT       NOT NULL,
    req_id          VARCHAR(64)  NOT NULL,
    device_instance INT          NOT NULL,
    device_name     VARCHAR(128),
    objects         JSONB,
    adopted         BOOLEAN      NOT NULL DEFAULT FALSE,
    discovered_at   TIMESTAMP WITH TIME ZONE
);

CREATE TABLE gateway_config_notification (
    id             BIGINT       PRIMARY KEY,
    project_id     BIGINT       NOT NULL,
    gateway_id     BIGINT       NOT NULL,
    config_version BIGINT       NOT NULL,
    topic          VARCHAR(256) NOT NULL,
    payload        JSONB        NOT NULL,
    status         VARCHAR(16)  NOT NULL DEFAULT 'PENDING',
    created_at     TIMESTAMP WITH TIME ZONE,
    published_at   TIMESTAMP WITH TIME ZONE
);

-- 点位批量导入与标签推荐（T15）
CREATE TABLE point_import_batch (
    id            BIGINT       PRIMARY KEY,
    project_id    BIGINT       NOT NULL,
    import_token  VARCHAR(64)  NOT NULL,
    file_name     VARCHAR(256),
    total         INT          NOT NULL DEFAULT 0,
    valid_count   INT          NOT NULL DEFAULT 0,
    invalid_count INT          NOT NULL DEFAULT 0,
    errors        JSONB,
    rows          JSONB,
    status        VARCHAR(16)  NOT NULL DEFAULT 'VALIDATED',
    created_at    TIMESTAMP WITH TIME ZONE,
    created_by    BIGINT,
    expires_at    TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE tag_name_rule (
    id         BIGINT       PRIMARY KEY,
    project_id BIGINT,
    pattern    VARCHAR(256) NOT NULL,
    markers    VARCHAR(64) ARRAY NOT NULL,
    confidence NUMERIC(3, 2) NOT NULL DEFAULT 1.0
);

INSERT INTO tag_name_rule (id, project_id, pattern, markers, confidence) VALUES
    (6001, NULL, '(?i)(SAT|送风温度|supply.?air.?temp)', ARRAY['supply','air','temp','sensor'], 0.95),
    (6004, NULL, '(?i)(室内温度|房间温度|zone.?air.?temp|room.?temp)', ARRAY['zone','air','temp','sensor'], 0.90),
    (6008, NULL, '(?i)(有功电能|电度|kWh|active.?energy)', ARRAY['elec','energy','active','total','sensor'], 0.95),
    (6012, NULL, '(?i)(运行状态|run.?status|running)', ARRAY['run','sensor'], 0.90);

INSERT INTO tag_def (id, project_id, name, kind, tag_group, applies_to, label_zh) VALUES
    (1, NULL, 'sensor',  'MARKER', 'FUNCTION',  ARRAY['POINT'], '测量值'),
    (2, NULL, 'sp',      'MARKER', 'FUNCTION',  ARRAY['POINT'], '设定值'),
    (3, NULL, 'temp',    'MARKER', 'QUANTITY',  ARRAY['POINT'], '温度'),
    (4, NULL, 'energy',  'MARKER', 'QUANTITY',  ARRAY['POINT'], '电能'),
    (5, NULL, 'run',     'MARKER', 'QUANTITY',  ARRAY['POINT'], '运行状态'),
    (6, NULL, 'air',     'MARKER', 'SUBSTANCE', ARRAY['POINT'], '空气'),
    (7, NULL, 'water',   'MARKER', 'SUBSTANCE', ARRAY['POINT'], '水'),
    (8, NULL, 'chilled', 'MARKER', 'SUBSTANCE', ARRAY['POINT'], '冷冻水'),
    (9, NULL, 'elec',    'MARKER', 'SUBSTANCE', ARRAY['POINT'], '电'),
    (10, NULL, 'supply', 'MARKER', 'POSITION',  ARRAY['POINT'], '送风/供水'),
    (11, NULL, 'return', 'MARKER', 'POSITION',  ARRAY['POINT'], '回风/回水'),
    (12, NULL, 'active', 'MARKER', 'MODIFIER',  ARRAY['POINT'], '有功'),
    (13, NULL, 'total',  'MARKER', 'MODIFIER',  ARRAY['POINT'], '累计'),
    (14, NULL, 'fan',    'MARKER', 'EQUIP',     ARRAY['EQUIP'], '风机');

INSERT INTO brick_mapping (id, entity_kind, required_markers, equip_type, brick_class, priority) VALUES
    (101, 'POINT', ARRAY['supply','air','temp','sensor'], NULL, 'Supply_Air_Temperature_Sensor', 100),
    (102, 'POINT', ARRAY['return','air','temp','sensor'], NULL, 'Return_Air_Temperature_Sensor', 100),
    (103, 'POINT', ARRAY['supply','air','temp','sp'], NULL, 'Supply_Air_Temperature_Setpoint', 100),
    (104, 'POINT', ARRAY['supply','chilled','water','temp','sensor'], NULL,
        'Chilled_Water_Supply_Temperature_Sensor', 120),
    (105, 'POINT', ARRAY['elec','energy','active','total','sensor'], NULL, 'Active_Energy_Sensor', 120),
    (106, 'POINT', ARRAY['run','sensor'], 'fan', 'Fan_Status', 110),
    (201, 'EQUIP', ARRAY['fan'], NULL, 'Fan', 100);

INSERT INTO unit_def (code, symbol, quantity, si_factor, si_offset) VALUES
    ('degC', '°C', 'temp', 1, 273.15),
    ('kWh', 'kWh', 'energy', 3600000, 0),
    ('kW', 'kW', 'power', 1000, 0);

CREATE TABLE equip_template (
    id          BIGINT       PRIMARY KEY,
    project_id  BIGINT,
    equip_type  VARCHAR(32)  NOT NULL,
    name        VARCHAR(128) NOT NULL,
    markers     VARCHAR(64) ARRAY,
    point_specs JSONB        NOT NULL,
    version     INT          NOT NULL DEFAULT 0
);

INSERT INTO equip_template (id, project_id, equip_type, name, markers, point_specs, version) VALUES
    (5001, NULL, 'ahu', '定风量空调箱（测试）', ARRAY['ahu'],
     JSON '[
       {"semanticKey":"supply-air-temp-sensor","valueType":"ANALOG","unit":"degC","required":true,"writable":false,"displayName":"送风温度","precision":1},
       {"semanticKey":"supply-air-run-sensor","valueType":"DIGITAL","required":true,"writable":false,"displayName":"送风机运行状态"},
       {"semanticKey":"supply-air-temp-sp","valueType":"ANALOG","unit":"degC","required":false,"writable":true,"displayName":"送风温度设定","precision":1}
     ]', 0);
