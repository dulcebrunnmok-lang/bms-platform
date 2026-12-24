-- 重算队列（domain-model 10.4）：补传数据晚于流计算窗口到达时，需要重算的“点位 + 时间段”。
--
-- 说明：
-- 1. 存储方案在 T23 确定：选 PostgreSQL 而不是 Redis Stream。重算任务需要被平台侧定时任务
--    跨实例、可重试地消费，并保留 attempts 便于排查；Redis 数据“可以完全丢失”（domain-model 第 11 节），
--    不适合承载需要补偿的业务任务。
-- 2. 主键 (point_id, from_ms, to_ms) 保证重复入队幂等（T05 的 RecomputeQueue 约定）。
-- 3. 本表只存“要重算哪一段”，不存读数，符合“时序数据不进关系库”的约束。

CREATE TABLE ts_recompute_task (
    project_id BIGINT      NOT NULL,
    point_id   BIGINT      NOT NULL,
    value_type VARCHAR(16) NOT NULL,
    from_ms    BIGINT      NOT NULL,
    to_ms      BIGINT      NOT NULL,
    status     VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    attempts   INT         NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    claimed_at TIMESTAMPTZ,
    PRIMARY KEY (point_id, from_ms, to_ms)
);
CREATE INDEX ix_ts_recompute_pending ON ts_recompute_task (status, created_at);
CREATE INDEX ix_ts_recompute_project ON ts_recompute_task (project_id);
