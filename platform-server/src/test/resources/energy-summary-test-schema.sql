-- T42 查询与汇总接口测试使用的 H2 结构（与 V202612242400/V202612242500/V202612242600 一致）。
DROP TABLE IF EXISTS energy_summary_daily;
DROP TABLE IF EXISTS energy_settlement_daily;
DROP TABLE IF EXISTS meter_allocation;
DROP TABLE IF EXISTS carbon_factor;
DROP TABLE IF EXISTS meter;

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
