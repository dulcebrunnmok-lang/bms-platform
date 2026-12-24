-- T33 集成测试使用的 H2 结构与 V202612242200__alarm_init.sql 保持一致（仅测试）。
DROP TABLE IF EXISTS alarm_rule;
DROP TABLE IF EXISTS alarm_event;
DROP TABLE IF EXISTS alarm_shelf;
DROP TABLE IF EXISTS alarm_notify_policy;

CREATE TABLE alarm_rule (
    id               BIGINT       PRIMARY KEY,
    project_id       BIGINT       NOT NULL,
    name             VARCHAR(128) NOT NULL,
    scope_kind       VARCHAR(16)  NOT NULL,
    point_id         BIGINT,
    selector         JSONB,
    rule_type        VARCHAR(16)  NOT NULL,
    params           JSONB        NOT NULL,
    level            SMALLINT     NOT NULL,
    notify_policy_id BIGINT,
    enabled          BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at       TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    updated_at       TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    created_by       BIGINT,
    updated_by       BIGINT,
    version          INT          NOT NULL DEFAULT 0,
    deleted          BOOLEAN      NOT NULL DEFAULT FALSE
);
CREATE INDEX ix_alarm_rule_project ON alarm_rule (project_id, enabled);

CREATE TABLE alarm_event (
    id               BIGINT       PRIMARY KEY,
    project_id       BIGINT       NOT NULL,
    rule_id          BIGINT       NOT NULL,
    point_id         BIGINT       NOT NULL,
    equip_id         BIGINT,
    space_id         BIGINT,
    gateway_id       BIGINT,
    level            SMALLINT     NOT NULL,
    status           VARCHAR(16)  NOT NULL,
    trigger_value    DOUBLE PRECISION,
    triggered_at     TIMESTAMP WITH TIME ZONE NOT NULL,
    cleared_at       TIMESTAMP WITH TIME ZONE,
    acked_at         TIMESTAMP WITH TIME ZONE,
    acked_by         BIGINT,
    closed_at        TIMESTAMP WITH TIME ZONE,
    closed_by        BIGINT,
    suppressed_by    BIGINT,
    occurrence_count INT          NOT NULL DEFAULT 1,
    source           VARCHAR(8)   NOT NULL DEFAULT 'RULE',
    note             VARCHAR(500),
    ack_note         VARCHAR(500),
    rule_name        VARCHAR(128),
    point_name       VARCHAR(128),
    notify_policy_id BIGINT,
    escalated_at     TIMESTAMP WITH TIME ZONE,
    last_notified_at TIMESTAMP WITH TIME ZONE
);
CREATE INDEX ix_alarm_event_project_status ON alarm_event (project_id, status);
CREATE INDEX ix_alarm_event_rule_point ON alarm_event (rule_id, point_id, status);

CREATE TABLE alarm_shelf (
    id         BIGINT       PRIMARY KEY,
    project_id BIGINT       NOT NULL,
    point_ids  JSONB,
    equip_ids  JSONB,
    reason     VARCHAR(500) NOT NULL,
    begins_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    ends_at    TIMESTAMP WITH TIME ZONE NOT NULL,
    created_by BIGINT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now()
);

CREATE TABLE alarm_notify_policy (
    id                     BIGINT       PRIMARY KEY,
    project_id             BIGINT       NOT NULL,
    name                   VARCHAR(128) NOT NULL,
    channels               JSONB        NOT NULL,
    escalate_after_minutes INT,
    enabled                BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at             TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    updated_at             TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    created_by             BIGINT,
    updated_by             BIGINT,
    deleted                BOOLEAN      NOT NULL DEFAULT FALSE
);
