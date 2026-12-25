-- M13 AI 能耗异常检测（T63）：检测结果、用户反馈与权限码。
CREATE TABLE ai_anomaly (
    id            BIGINT       PRIMARY KEY,
    project_id    BIGINT       NOT NULL,
    meter_id      VARCHAR(64)  NOT NULL,
    at            TIMESTAMPTZ  NOT NULL,
    expected_usage NUMERIC(18, 4),
    actual_usage  NUMERIC(18, 4),
    score         NUMERIC(12, 4),
    reason        VARCHAR(32),
    feedback      VARCHAR(24)  NOT NULL DEFAULT 'NONE',
    feedback_by   BIGINT,
    feedback_note VARCHAR(512),
    feedback_at   TIMESTAMPTZ,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX ux_ai_anomaly_point ON ai_anomaly (project_id, meter_id, at);
CREATE INDEX ix_ai_anomaly_project ON ai_anomaly (project_id, at DESC);

INSERT INTO iam_permission (id, code, module, resource, action, name) VALUES
    (6701, 'ai:anomaly:read', 'ai', 'anomaly', 'read', '查看能耗异常'),
    (6702, 'ai:anomaly:feedback', 'ai', 'anomaly', 'feedback', '反馈能耗异常'),
    (6703, 'ai:anomaly:write', 'ai', 'anomaly', 'write', '写入能耗异常（服务账号）');
