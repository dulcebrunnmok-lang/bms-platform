-- M08 维度汇总（T42）：domain-model.md 8.6、energy-calculation.md 第 8、9、11 节。
-- 汇总按“项目 + 日期 + 维度 + 能源类型”唯一，日结算完成后重算，人工修正后再次重算。

CREATE TABLE energy_summary_daily (
    id            BIGINT        PRIMARY KEY,
    project_id    BIGINT        NOT NULL,
    stat_date     DATE          NOT NULL,
    dim_kind      VARCHAR(16)   NOT NULL,
    dim_id        VARCHAR(32)   NOT NULL,
    energy_type   VARCHAR(16)   NOT NULL,
    usage         NUMERIC(18,4) NOT NULL,
    carbon_kg     NUMERIC(18,4) NOT NULL DEFAULT 0,
    quality       VARCHAR(16)   NOT NULL,
    factor_year   INT,
    factor_stale  BOOLEAN       NOT NULL DEFAULT FALSE,
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_energy_summary_dim
        CHECK (dim_kind IN ('PROJECT', 'SPACE', 'CATEGORY', 'TENANT')),
    CONSTRAINT ck_energy_summary_quality
        CHECK (quality IN ('COMPLETE', 'ESTIMATED', 'MANUAL', 'INCOMPLETE'))
);
-- 不变量：同一项目、同一天、同一维度、同一能源类型只有一条汇总。
CREATE UNIQUE INDEX ux_energy_summary_daily
    ON energy_summary_daily (project_id, stat_date, dim_kind, dim_id, energy_type);
CREATE INDEX ix_energy_summary_project_date
    ON energy_summary_daily (project_id, stat_date);

-- 维度汇总与查询相关权限码（api-design.md 第 2 节）。
INSERT INTO iam_permission (id, code, module, resource, action, name) VALUES
    (6213, 'nrg:summary:read', 'nrg', 'summary', 'read', '查看能耗汇总与指标'),
    (6214, 'nrg:summary:recalc', 'nrg', 'summary', 'recalc', '触发能耗重算');
