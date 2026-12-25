-- T60 策略联动接口测试使用的 H2 结构（与 V202612242900__strategy_init.sql 一致）。
DROP TABLE IF EXISTS calendar;
DROP TABLE IF EXISTS schedule;
DROP TABLE IF EXISTS scene;
DROP TABLE IF EXISTS strategy_execution;

CREATE TABLE calendar (
    id         BIGINT       PRIMARY KEY,
    project_id BIGINT       NOT NULL,
    name       VARCHAR(128) NOT NULL,
    holidays   JSONB        NOT NULL DEFAULT '[]',
    created_by BIGINT,
    created_at TIMESTAMP WITH TIME ZONE,
    updated_at TIMESTAMP WITH TIME ZONE,
    updated_by BIGINT,
    version    INT          NOT NULL DEFAULT 0,
    deleted    BOOLEAN      NOT NULL DEFAULT FALSE
);

CREATE TABLE schedule (
    id          BIGINT       PRIMARY KEY,
    project_id  BIGINT       NOT NULL,
    name        VARCHAR(128) NOT NULL,
    calendar_id BIGINT,
    enabled     BOOLEAN      NOT NULL DEFAULT TRUE,
    slots       JSONB        NOT NULL,
    exceptions  JSONB        NOT NULL DEFAULT '[]',
    created_by  BIGINT       NOT NULL,
    created_at  TIMESTAMP WITH TIME ZONE,
    updated_at  TIMESTAMP WITH TIME ZONE,
    updated_by  BIGINT,
    version     INT          NOT NULL DEFAULT 0,
    deleted     BOOLEAN      NOT NULL DEFAULT FALSE
);

CREATE TABLE scene (
    id               BIGINT       PRIMARY KEY,
    project_id       BIGINT       NOT NULL,
    name             VARCHAR(128) NOT NULL,
    enabled          BOOLEAN      NOT NULL DEFAULT TRUE,
    interval_s       INT          NOT NULL DEFAULT 2,
    failure_strategy VARCHAR(16)  NOT NULL DEFAULT 'STOP',
    actions          JSONB        NOT NULL,
    created_by       BIGINT       NOT NULL,
    created_at       TIMESTAMP WITH TIME ZONE,
    updated_at       TIMESTAMP WITH TIME ZONE,
    updated_by       BIGINT,
    version          INT          NOT NULL DEFAULT 0,
    deleted          BOOLEAN      NOT NULL DEFAULT FALSE
);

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
    detail        JSONB       NOT NULL DEFAULT '[]',
    started_at    TIMESTAMP WITH TIME ZONE,
    finished_at   TIMESTAMP WITH TIME ZONE,
    created_by    BIGINT
);
