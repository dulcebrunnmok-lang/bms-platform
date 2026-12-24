-- M06 控制服务（T30）
-- 1. 项目控制设置（control-safety.md 9）：每个项目一行，未配置时使用默认值。
CREATE TABLE control_settings (
    project_id                          BIGINT      PRIMARY KEY,
    enabled                             BOOLEAN     NOT NULL DEFAULT TRUE,
    max_commands_per_user_per_minute    INT         NOT NULL DEFAULT 30,
    max_commands_per_project_per_second INT         NOT NULL DEFAULT 20,
    default_bacnet_priority_ui          INT         NOT NULL DEFAULT 8,
    default_bacnet_priority_schedule    INT         NOT NULL DEFAULT 12,
    default_bacnet_priority_rule        INT         NOT NULL DEFAULT 14,
    updated_at                          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by                          BIGINT,
    CONSTRAINT ck_control_settings_priority CHECK (
        default_bacnet_priority_ui BETWEEN 8 AND 16
        AND default_bacnet_priority_schedule BETWEEN 8 AND 16
        AND default_bacnet_priority_rule BETWEEN 8 AND 16)
);

-- 2. 控制指令记录（domain-model 9.3）：只允许插入与状态流转，禁止修改目标值和删除。
--    生产环境按月分区；这里先建普通表，分区在数据量评估后通过迁移补齐。
CREATE TABLE control_command (
    id             BIGINT      PRIMARY KEY,
    project_id     BIGINT      NOT NULL,
    point_id       BIGINT      NOT NULL,
    equip_id       BIGINT,
    gateway_id     BIGINT,
    action         VARCHAR(16) NOT NULL DEFAULT 'WRITE',
    target_value   JSONB,
    source         VARCHAR(16) NOT NULL,
    requested_by   BIGINT      NOT NULL,
    status         VARCHAR(16) NOT NULL,
    reject_reason  TEXT,
    reason         TEXT,
    ack_stage      VARCHAR(16),
    sent_at        TIMESTAMPTZ,
    acked_at       TIMESTAMPTZ,
    readback_value DOUBLE PRECISION,
    expire_at      TIMESTAMPTZ,
    timeout_at     TIMESTAMPTZ,
    trace_id       VARCHAR(64),
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_control_command_status CHECK (
        status IN ('PENDING', 'REJECTED', 'SENT', 'SUCCESS', 'FAILED', 'TIMEOUT')),
    CONSTRAINT ck_control_command_action CHECK (action IN ('WRITE', 'RELEASE')),
    CONSTRAINT ck_control_command_source CHECK (source IN ('UI', 'SCHEDULE', 'SCENE', 'RULE', 'AI', 'API'))
);
CREATE INDEX ix_control_command_project ON control_command (project_id, created_at DESC);
CREATE INDEX ix_control_command_point ON control_command (project_id, point_id, created_at DESC);
CREATE INDEX ix_control_command_waiting ON control_command (status, timeout_at)
    WHERE status IN ('PENDING', 'SENT');

-- 3. 设备检修锁定（control-safety.md 9）：锁定期间该设备全部点位拒绝写入。
CREATE TABLE control_maintenance_lock (
    id                 BIGINT      PRIMARY KEY,
    project_id         BIGINT      NOT NULL,
    equip_id           BIGINT      NOT NULL,
    locked_by          BIGINT      NOT NULL,
    reason             TEXT,
    locked_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    expected_unlock_at TIMESTAMPTZ NOT NULL,
    unlocked_at        TIMESTAMPTZ,
    unlocked_by        BIGINT
);
CREATE UNIQUE INDEX ux_control_maintenance_active ON control_maintenance_lock (project_id, equip_id)
    WHERE unlocked_at IS NULL;
CREATE INDEX ix_control_maintenance_equip ON control_maintenance_lock (project_id, equip_id, expected_unlock_at);

-- 4. 控制权限码（api-design.md 第 2 节）
INSERT INTO iam_permission (id, code, module, resource, action, name) VALUES
    (6001, 'ctl:command:execute', 'ctl', 'command', 'execute', '下发控制指令'),
    (6002, 'ctl:command:read', 'ctl', 'command', 'read', '查看控制指令记录'),
    (6003, 'ctl:setting:read', 'ctl', 'setting', 'read', '查看项目控制设置'),
    (6004, 'ctl:setting:write', 'ctl', 'setting', 'write', '修改项目控制设置');
