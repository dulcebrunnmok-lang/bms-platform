-- M05 实时与历史查询（T24）
-- 1. 异步任务表（api-design.md 第 4 节）：导出、报表生成、能耗重算共用的任务登记，
--    任务状态经 GET /api/v1/tasks/{taskId} 查询（common.yaml 的 TaskStatus）。
CREATE TABLE async_task (
    id          BIGINT       PRIMARY KEY,
    project_id  BIGINT       NOT NULL,
    type        VARCHAR(32)  NOT NULL,
    status      VARCHAR(16)  NOT NULL,
    progress    DOUBLE PRECISION,
    result      JSONB,
    error       TEXT,
    created_by  BIGINT,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    finished_at TIMESTAMPTZ,
    CONSTRAINT ck_async_task_status CHECK (status IN ('PENDING', 'RUNNING', 'SUCCESS', 'FAILED'))
);
CREATE INDEX ix_async_task_project ON async_task (project_id, id DESC);

-- 2. 实时与历史查询权限码（api-design.md 第 2 节：{模块}:{资源}:{动作}）
INSERT INTO iam_permission (id, code, module, resource, action, name) VALUES
    (5001, 'rt:value:read', 'rt', 'value', 'read', '查看实时值与历史曲线');
