-- M07 告警通知与升级（T34）
-- 1. 通知策略（contracts/openapi/alarm.yaml 的 NotifyPolicy）：渠道通过适配器扩展。
CREATE TABLE alarm_notify_policy (
    id                    BIGINT       PRIMARY KEY,
    project_id            BIGINT       NOT NULL,
    name                  VARCHAR(128) NOT NULL,
    channels              JSONB        NOT NULL,
    escalate_after_minutes INT,
    enabled               BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by            BIGINT,
    updated_by            BIGINT,
    deleted               BOOLEAN      NOT NULL DEFAULT FALSE
);
CREATE INDEX ix_alarm_notify_policy_project ON alarm_notify_policy (project_id) WHERE deleted = FALSE;

-- 2. 事件记录通知状态：升级只通知一次，避免重复打扰。
ALTER TABLE alarm_event ADD COLUMN notify_policy_id BIGINT;
ALTER TABLE alarm_event ADD COLUMN escalated_at TIMESTAMPTZ;
ALTER TABLE alarm_event ADD COLUMN last_notified_at TIMESTAMPTZ;
CREATE INDEX ix_alarm_event_escalation ON alarm_event (status, triggered_at)
    WHERE status = 'ACTIVE_UNACK';

-- 3. 通知策略权限码（api-design.md 第 2 节）
INSERT INTO iam_permission (id, code, module, resource, action, name) VALUES
    (6111, 'alm:notify:read', 'alm', 'notify', 'read', '查看通知策略'),
    (6112, 'alm:notify:write', 'alm', 'notify', 'write', '维护通知策略');
