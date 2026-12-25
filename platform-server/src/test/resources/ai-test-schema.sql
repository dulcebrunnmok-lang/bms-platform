-- T63 AI 集成测试使用的 H2 结构（仅测试）。
DROP TABLE IF EXISTS ai_anomaly;

CREATE TABLE ai_anomaly (
    id             BIGINT       PRIMARY KEY,
    project_id     BIGINT       NOT NULL,
    meter_id       VARCHAR(64)  NOT NULL,
    at             TIMESTAMP WITH TIME ZONE NOT NULL,
    expected_usage NUMERIC(18, 4),
    actual_usage   NUMERIC(18, 4),
    score          NUMERIC(12, 4),
    reason         VARCHAR(32),
    feedback       VARCHAR(24)  NOT NULL DEFAULT 'NONE',
    feedback_by    BIGINT,
    feedback_note  VARCHAR(512),
    feedback_at    TIMESTAMP WITH TIME ZONE,
    created_at     TIMESTAMP WITH TIME ZONE
);
