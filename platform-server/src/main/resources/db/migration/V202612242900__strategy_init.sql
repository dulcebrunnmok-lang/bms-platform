-- M09 策略联动（T60）：节假日日历、日程、场景与执行记录。

CREATE TABLE calendar (
    id         BIGINT      PRIMARY KEY,
    project_id BIGINT      NOT NULL,
    name       VARCHAR(128) NOT NULL,
    holidays   JSONB       NOT NULL DEFAULT '[]'::jsonb,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    version    INT         NOT NULL DEFAULT 0,
    deleted    BOOLEAN     NOT NULL DEFAULT FALSE
);
CREATE INDEX ix_calendar_project ON calendar (project_id);

CREATE TABLE schedule (
    id          BIGINT       PRIMARY KEY,
    project_id  BIGINT       NOT NULL,
    name        VARCHAR(128) NOT NULL,
    calendar_id BIGINT,
    enabled     BOOLEAN      NOT NULL DEFAULT TRUE,
    slots       JSONB        NOT NULL,
    exceptions  JSONB        NOT NULL DEFAULT '[]'::jsonb,
    created_by  BIGINT       NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by  BIGINT,
    version     INT          NOT NULL DEFAULT 0,
    deleted     BOOLEAN      NOT NULL DEFAULT FALSE
);
CREATE INDEX ix_schedule_project ON schedule (project_id, enabled);

CREATE TABLE scene (
    id               BIGINT       PRIMARY KEY,
    project_id       BIGINT       NOT NULL,
    name             VARCHAR(128) NOT NULL,
    enabled          BOOLEAN      NOT NULL DEFAULT TRUE,
    interval_s       INT          NOT NULL DEFAULT 2,
    failure_strategy VARCHAR(16)  NOT NULL DEFAULT 'STOP',
    actions          JSONB        NOT NULL,
    created_by       BIGINT       NOT NULL,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by       BIGINT,
    version          INT          NOT NULL DEFAULT 0,
    deleted          BOOLEAN      NOT NULL DEFAULT FALSE
);
CREATE INDEX ix_scene_project ON scene (project_id);

-- 执行记录：场景/日程每次执行一行，动作结果保存在 detail（control-safety 8.1）。
CREATE TABLE strategy_execution (
    id            BIGINT      PRIMARY KEY,
    project_id    BIGINT      NOT NULL,
    trigger_type  VARCHAR(16) NOT NULL,
    scene_id      BIGINT,
    schedule_id   BIGINT,
    status        VARCHAR(16) NOT NULL,
    total_actions INT         NOT NULL DEFAULT 0,
    succeeded     INT         NOT NULL DEFAULT 0,
    failed        INT         NOT NULL DEFAULT 0,
    message       VARCHAR(512),
    detail        JSONB       NOT NULL DEFAULT '[]'::jsonb,
    started_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    finished_at   TIMESTAMPTZ,
    created_by    BIGINT
);
CREATE INDEX ix_strategy_execution_project ON strategy_execution (project_id, started_at DESC);

-- 策略联动权限码。
INSERT INTO iam_permission (id, code, module, resource, action, name) VALUES
    (6401, 'strategy:schedule:read', 'strategy', 'schedule', 'read', '查看日程'),
    (6402, 'strategy:schedule:write', 'strategy', 'schedule', 'write', '维护日程'),
    (6403, 'strategy:calendar:read', 'strategy', 'calendar', 'read', '查看节假日日历'),
    (6404, 'strategy:calendar:write', 'strategy', 'calendar', 'write', '维护节假日日历'),
    (6405, 'strategy:scene:read', 'strategy', 'scene', 'read', '查看场景'),
    (6406, 'strategy:scene:write', 'strategy', 'scene', 'write', '维护场景'),
    (6407, 'strategy:scene:execute', 'strategy', 'scene', 'execute', '执行场景');
