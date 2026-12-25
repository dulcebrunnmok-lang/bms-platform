-- T62 运维集成测试使用的 H2 结构（仅测试）。
DROP TABLE IF EXISTS async_task;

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
