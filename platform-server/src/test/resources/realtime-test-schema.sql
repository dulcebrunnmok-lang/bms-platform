-- M05 实时与历史查询的测试库表（H2 PostgreSQL 兼容模式）
-- 只声明被查询链路用到的表：point（点位基础信息）、async_task（异步任务）
DROP TABLE IF EXISTS async_task;
DROP TABLE IF EXISTS point;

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

CREATE TABLE async_task (
    id          BIGINT       PRIMARY KEY,
    project_id  BIGINT       NOT NULL,
    type        VARCHAR(32)  NOT NULL,
    status      VARCHAR(16)  NOT NULL,
    progress    DOUBLE PRECISION,
    result      JSONB,
    error       TEXT,
    created_by  BIGINT,
    created_at  TIMESTAMP WITH TIME ZONE,
    finished_at TIMESTAMP WITH TIME ZONE
);
