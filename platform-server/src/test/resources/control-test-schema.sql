-- M06 控制服务的测试库表（H2 PostgreSQL 兼容模式）
DROP TABLE IF EXISTS control_maintenance_lock;
DROP TABLE IF EXISTS control_command;
DROP TABLE IF EXISTS control_settings;

CREATE TABLE control_settings (
    project_id                          BIGINT      PRIMARY KEY,
    enabled                             BOOLEAN     NOT NULL,
    max_commands_per_user_per_minute    INT         NOT NULL,
    max_commands_per_project_per_second INT         NOT NULL,
    default_bacnet_priority_ui          INT         NOT NULL,
    default_bacnet_priority_schedule    INT         NOT NULL,
    default_bacnet_priority_rule        INT         NOT NULL,
    updated_at                          TIMESTAMP WITH TIME ZONE,
    updated_by                          BIGINT
);

CREATE TABLE control_command (
    id             BIGINT      PRIMARY KEY,
    project_id     BIGINT      NOT NULL,
    point_id       BIGINT      NOT NULL,
    equip_id       BIGINT,
    gateway_id     BIGINT,
    action         VARCHAR(16) NOT NULL,
    target_value   JSONB,
    source         VARCHAR(16) NOT NULL,
    requested_by   BIGINT      NOT NULL,
    status         VARCHAR(16) NOT NULL,
    reject_reason  TEXT,
    reason         TEXT,
    ack_stage      VARCHAR(16),
    sent_at        TIMESTAMP WITH TIME ZONE,
    acked_at       TIMESTAMP WITH TIME ZONE,
    readback_value DOUBLE PRECISION,
    expire_at      TIMESTAMP WITH TIME ZONE,
    timeout_at     TIMESTAMP WITH TIME ZONE,
    trace_id       VARCHAR(64),
    created_at     TIMESTAMP WITH TIME ZONE,
    updated_at     TIMESTAMP WITH TIME ZONE
);

CREATE TABLE control_maintenance_lock (
    id                 BIGINT      PRIMARY KEY,
    project_id         BIGINT      NOT NULL,
    equip_id           BIGINT      NOT NULL,
    locked_by          BIGINT      NOT NULL,
    reason             TEXT,
    locked_at          TIMESTAMP WITH TIME ZONE,
    expected_unlock_at TIMESTAMP WITH TIME ZONE NOT NULL,
    unlocked_at        TIMESTAMP WITH TIME ZONE,
    unlocked_by        BIGINT
);
