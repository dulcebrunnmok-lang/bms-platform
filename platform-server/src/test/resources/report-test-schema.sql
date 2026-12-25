-- T61 报表集成测试使用的 H2 结构（仅测试）。
DROP TABLE IF EXISTS report_record;
DROP TABLE IF EXISTS report_template;
DROP TABLE IF EXISTS async_task;

CREATE TABLE report_template (
    id         BIGINT       PRIMARY KEY,
    project_id BIGINT       NOT NULL,
    name       VARCHAR(128) NOT NULL,
    kind       VARCHAR(32)  NOT NULL,
    cron_expr  VARCHAR(64),
    enabled    BOOLEAN      NOT NULL DEFAULT TRUE,
    params     JSONB        NOT NULL DEFAULT '{}',
    created_by BIGINT,
    created_at TIMESTAMP WITH TIME ZONE,
    updated_at TIMESTAMP WITH TIME ZONE,
    updated_by BIGINT,
    version    INT          NOT NULL DEFAULT 0,
    deleted    BOOLEAN      NOT NULL DEFAULT FALSE
);

CREATE TABLE report_record (
    id           BIGINT       PRIMARY KEY,
    project_id   BIGINT       NOT NULL,
    template_id  BIGINT,
    name         VARCHAR(160) NOT NULL,
    kind         VARCHAR(32)  NOT NULL,
    period_start DATE         NOT NULL,
    period_end   DATE         NOT NULL,
    status       VARCHAR(16)  NOT NULL DEFAULT 'PENDING',
    content      JSONB,
    error        VARCHAR(512),
    generated_at TIMESTAMP WITH TIME ZONE,
    created_by   BIGINT,
    created_at   TIMESTAMP WITH TIME ZONE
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
