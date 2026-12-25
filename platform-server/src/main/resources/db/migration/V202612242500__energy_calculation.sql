-- M08 能耗计算（T41）：日结算、人工修正差异、计算溯源
-- 对应 energy-calculation.md 第 7、10、11 节与 domain-model.md 8.6。

-- 1. 单表日结算：项目时区的自然日，可人工修正、可审计。
CREATE TABLE energy_settlement_daily (
    id             BIGINT       PRIMARY KEY,
    project_id     BIGINT       NOT NULL,
    meter_id       BIGINT       NOT NULL,
    stat_date      DATE         NOT NULL,
    usage          NUMERIC(18,4) NOT NULL,
    quality        VARCHAR(16)  NOT NULL,
    valid_ratio    NUMERIC(5,4) NOT NULL DEFAULT 1,
    trace          JSONB,
    calc_version   INT          NOT NULL DEFAULT 1,
    adjusted       BOOLEAN      NOT NULL DEFAULT FALSE,
    original_usage NUMERIC(18,4),
    adjust_reason  VARCHAR(500),
    adjusted_by    BIGINT,
    adjusted_at    TIMESTAMPTZ,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_energy_settlement_quality
        CHECK (quality IN ('COMPLETE', 'ESTIMATED', 'MANUAL', 'INCOMPLETE'))
);
CREATE UNIQUE INDEX ux_energy_settlement_meter_date ON energy_settlement_daily (meter_id, stat_date);
CREATE INDEX ix_energy_settlement_project_date ON energy_settlement_daily (project_id, stat_date);

-- 2. 重算差异：已被人工修正的日结算不覆盖，而是生成待审核的差异记录（不变量 12）。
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
    created_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_energy_settlement_diff_status
        CHECK (status IN ('PENDING_REVIEW', 'ACCEPTED', 'REJECTED'))
);
CREATE INDEX ix_energy_settlement_diff_pending
    ON energy_settlement_diff (project_id, status, stat_date);

-- 3. 计算相关权限码（api-design.md 第 2 节）。
INSERT INTO iam_permission (id, code, module, resource, action, name) VALUES
    (6211, 'nrg:settlement:read', 'nrg', 'settlement', 'read', '查看日结算'),
    (6212, 'nrg:settlement:adjust', 'nrg', 'settlement', 'adjust', '人工修正日结算');
