-- T41 集成测试使用的 H2 结构，与 V202612242400/V202612242500/V202612242600 保持一致（仅测试）。
DROP TABLE IF EXISTS energy_summary_daily;
DROP TABLE IF EXISTS energy_settlement_diff;
DROP TABLE IF EXISTS energy_settlement_daily;
DROP TABLE IF EXISTS ts_recompute_task;
DROP TABLE IF EXISTS meter_replacement;
DROP TABLE IF EXISTS meter_ratio_history;
DROP TABLE IF EXISTS meter_allocation;
DROP TABLE IF EXISTS carbon_factor;
DROP TABLE IF EXISTS meter;
DROP TABLE IF EXISTS project;

CREATE TABLE project (
    id         BIGINT       PRIMARY KEY,
    org_id     BIGINT,
    code       VARCHAR(32)  NOT NULL,
    name       VARCHAR(128) NOT NULL,
    timezone   VARCHAR(64)  NOT NULL DEFAULT 'Asia/Shanghai',
    status     VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP WITH TIME ZONE,
    updated_at TIMESTAMP WITH TIME ZONE,
    version    INT          NOT NULL DEFAULT 0
);

CREATE TABLE meter (
    id                 BIGINT       PRIMARY KEY,
    project_id         BIGINT       NOT NULL,
    code               VARCHAR(64)  NOT NULL,
    name               VARCHAR(128) NOT NULL,
    meter_kind         VARCHAR(16)  NOT NULL,
    point_id           BIGINT,
    formula            VARCHAR(512),
    energy_type        VARCHAR(16)  NOT NULL,
    unit               VARCHAR(16)  NOT NULL,
    parent_id          BIGINT,
    category_code      VARCHAR(16),
    is_billing         BOOLEAN      NOT NULL DEFAULT FALSE,
    rollover_value     DOUBLE PRECISION,
    max_hourly_usage   DOUBLE PRECISION,
    loss_threshold_pct NUMERIC(6,2) NOT NULL DEFAULT 5,
    enabled            BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at         TIMESTAMP WITH TIME ZONE,
    updated_at         TIMESTAMP WITH TIME ZONE,
    created_by         BIGINT,
    updated_by         BIGINT,
    version            INT          NOT NULL DEFAULT 0,
    deleted            BOOLEAN      NOT NULL DEFAULT FALSE
);

CREATE TABLE meter_ratio_history (
    id             BIGINT        PRIMARY KEY,
    project_id     BIGINT        NOT NULL,
    meter_id       BIGINT        NOT NULL,
    ct_ratio       NUMERIC(12,4),
    pt_ratio       NUMERIC(12,4),
    multiplier     NUMERIC(12,4) NOT NULL,
    effective_from TIMESTAMP WITH TIME ZONE NOT NULL,
    effective_to   TIMESTAMP WITH TIME ZONE,
    reason         VARCHAR(256),
    operator_id    BIGINT,
    created_at     TIMESTAMP WITH TIME ZONE
);

CREATE TABLE meter_replacement (
    id                  BIGINT      PRIMARY KEY,
    project_id          BIGINT      NOT NULL,
    meter_id            BIGINT      NOT NULL,
    replaced_at         TIMESTAMP WITH TIME ZONE NOT NULL,
    old_final_reading   DOUBLE PRECISION NOT NULL,
    new_initial_reading DOUBLE PRECISION NOT NULL,
    operator_id         BIGINT,
    remark              VARCHAR(500),
    created_at          TIMESTAMP WITH TIME ZONE
);

CREATE TABLE energy_settlement_daily (
    id             BIGINT        PRIMARY KEY,
    project_id     BIGINT        NOT NULL,
    meter_id       BIGINT        NOT NULL,
    stat_date      DATE          NOT NULL,
    usage          NUMERIC(18,4) NOT NULL,
    quality        VARCHAR(16)   NOT NULL,
    valid_ratio    NUMERIC(5,4)  NOT NULL DEFAULT 1,
    trace          JSONB,
    calc_version   INT           NOT NULL DEFAULT 1,
    adjusted       BOOLEAN       NOT NULL DEFAULT FALSE,
    original_usage NUMERIC(18,4),
    adjust_reason  VARCHAR(500),
    adjusted_by    BIGINT,
    adjusted_at    TIMESTAMP WITH TIME ZONE,
    created_at     TIMESTAMP WITH TIME ZONE,
    updated_at     TIMESTAMP WITH TIME ZONE
);
CREATE UNIQUE INDEX ux_energy_settlement_meter_date ON energy_settlement_daily (meter_id, stat_date);

CREATE TABLE energy_settlement_diff (
    id               BIGINT        PRIMARY KEY,
    project_id       BIGINT        NOT NULL,
    meter_id         BIGINT        NOT NULL,
    stat_date        DATE          NOT NULL,
    settlement_id    BIGINT        NOT NULL,
    settled_usage    NUMERIC(18,4) NOT NULL,
    recomputed_usage NUMERIC(18,4) NOT NULL,
    quality          VARCHAR(16)   NOT NULL,
    trace            JSONB,
    status           VARCHAR(16)   NOT NULL DEFAULT 'PENDING_REVIEW',
    created_at       TIMESTAMP WITH TIME ZONE
);

CREATE TABLE ts_recompute_task (
    project_id BIGINT      NOT NULL,
    point_id   BIGINT      NOT NULL,
    value_type VARCHAR(16) NOT NULL,
    from_ms    BIGINT      NOT NULL,
    to_ms      BIGINT      NOT NULL,
    status     VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    attempts   INT         NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE DEFAULT now(),
    claimed_at TIMESTAMP WITH TIME ZONE,
    PRIMARY KEY (point_id, from_ms, to_ms)
);

-- 维度汇总与碳排因子（T42）：日结算后生成维度汇总。
CREATE TABLE meter_allocation (
    id             BIGINT        PRIMARY KEY,
    project_id     BIGINT        NOT NULL,
    meter_id       BIGINT        NOT NULL,
    target_kind    VARCHAR(16)   NOT NULL,
    target_id      VARCHAR(32)   NOT NULL,
    coefficient    NUMERIC(6,4)  NOT NULL,
    effective_from TIMESTAMP WITH TIME ZONE NOT NULL,
    effective_to   TIMESTAMP WITH TIME ZONE,
    created_at     TIMESTAMP WITH TIME ZONE
);

CREATE TABLE carbon_factor (
    id          BIGINT        PRIMARY KEY,
    project_id  BIGINT,
    energy_type VARCHAR(16)   NOT NULL,
    grid_region VARCHAR(32),
    year        INT           NOT NULL,
    factor      NUMERIC(10,6) NOT NULL,
    unit        VARCHAR(32)   NOT NULL,
    source      VARCHAR(256),
    created_at  TIMESTAMP WITH TIME ZONE
);

CREATE TABLE energy_summary_daily (
    id           BIGINT        PRIMARY KEY,
    project_id   BIGINT        NOT NULL,
    stat_date    DATE          NOT NULL,
    dim_kind     VARCHAR(16)   NOT NULL,
    dim_id       VARCHAR(32)   NOT NULL,
    energy_type  VARCHAR(16)   NOT NULL,
    usage        NUMERIC(18,4) NOT NULL,
    carbon_kg    NUMERIC(18,4) NOT NULL DEFAULT 0,
    quality      VARCHAR(16)   NOT NULL,
    factor_year  INT,
    factor_stale BOOLEAN       NOT NULL DEFAULT FALSE,
    created_at   TIMESTAMP WITH TIME ZONE,
    updated_at   TIMESTAMP WITH TIME ZONE
);
CREATE UNIQUE INDEX ux_energy_summary_daily
    ON energy_summary_daily (project_id, stat_date, dim_kind, dim_id, energy_type);
