-- M07 告警引擎（T33）
-- 1. 告警规则（domain-model 9.1）：POINT 指定点位，SELECTOR 语义选择器（新增设备自动生效）。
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
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by       BIGINT,
    updated_by       BIGINT,
    version          INT          NOT NULL DEFAULT 0,
    deleted          BOOLEAN      NOT NULL DEFAULT FALSE,
    CONSTRAINT ck_alarm_rule_scope CHECK (scope_kind IN ('POINT', 'SELECTOR')),
    CONSTRAINT ck_alarm_rule_type CHECK (rule_type IN ('HIGH', 'LOW', 'STATE', 'COMM', 'ROC')),
    CONSTRAINT ck_alarm_rule_level CHECK (level BETWEEN 1 AND 4),
    CONSTRAINT ck_alarm_rule_scope_target CHECK (
        (scope_kind = 'POINT' AND point_id IS NOT NULL)
        OR (scope_kind = 'SELECTOR' AND selector IS NOT NULL))
);
CREATE INDEX ix_alarm_rule_project ON alarm_rule (project_id, enabled) WHERE deleted = FALSE;

-- 2. 告警事件（domain-model 9.2）：有生命周期的业务记录，禁止删除。
--    生产环境按月分区；这里先建普通表。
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
    triggered_at     TIMESTAMPTZ  NOT NULL,
    cleared_at       TIMESTAMPTZ,
    acked_at         TIMESTAMPTZ,
    acked_by         BIGINT,
    closed_at        TIMESTAMPTZ,
    closed_by        BIGINT,
    suppressed_by    BIGINT,
    occurrence_count INT          NOT NULL DEFAULT 1,
    source           VARCHAR(8)   NOT NULL DEFAULT 'RULE',
    note             VARCHAR(500),
    ack_note         VARCHAR(500),
    rule_name        VARCHAR(128),
    point_name       VARCHAR(128),
    CONSTRAINT ck_alarm_event_status CHECK (
        status IN ('ACTIVE_UNACK', 'ACTIVE_ACK', 'CLEARED_UNACK', 'CLOSED')),
    CONSTRAINT ck_alarm_event_source CHECK (source IN ('RULE', 'AI')),
    CONSTRAINT ck_alarm_event_level CHECK (level BETWEEN 1 AND 4)
);
CREATE INDEX ix_alarm_event_project_status ON alarm_event (project_id, status, triggered_at DESC);
CREATE INDEX ix_alarm_event_project_time ON alarm_event (project_id, triggered_at DESC);
CREATE INDEX ix_alarm_event_rule_point ON alarm_event (rule_id, point_id, status);
CREATE INDEX ix_alarm_event_suppressed ON alarm_event (suppressed_by) WHERE suppressed_by IS NOT NULL;

-- 3. 告警屏蔽（检修期间，到期自动解除）。
CREATE TABLE alarm_shelf (
    id         BIGINT       PRIMARY KEY,
    project_id BIGINT       NOT NULL,
    point_ids  JSONB,
    equip_ids  JSONB,
    reason     VARCHAR(500) NOT NULL,
    begins_at  TIMESTAMPTZ  NOT NULL,
    ends_at    TIMESTAMPTZ  NOT NULL,
    created_by BIGINT,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_alarm_shelf_window CHECK (ends_at > begins_at)
);
CREATE INDEX ix_alarm_shelf_project ON alarm_shelf (project_id, ends_at);

-- 4. 告警权限码（api-design.md 第 2 节）
INSERT INTO iam_permission (id, code, module, resource, action, name) VALUES
    (6101, 'alm:rule:read', 'alm', 'rule', 'read', '查看告警规则'),
    (6102, 'alm:rule:write', 'alm', 'rule', 'write', '维护告警规则'),
    (6103, 'alm:alarm:read', 'alm', 'alarm', 'read', '查看告警事件'),
    (6104, 'alm:alarm:handle', 'alm', 'alarm', 'handle', '确认与关闭告警'),
    (6105, 'alm:shelf:read', 'alm', 'shelf', 'read', '查看告警屏蔽'),
    (6106, 'alm:shelf:write', 'alm', 'shelf', 'write', '维护告警屏蔽');
