-- M08 计量模型（T40）：domain-model 8.1~8.5、不变量 4/6/7
-- 1. 分摊与统计维度：分项、租户、租户空间。
CREATE TABLE energy_category (
    id          BIGINT      PRIMARY KEY,
    project_id  BIGINT,
    code        VARCHAR(16) NOT NULL,
    parent_code VARCHAR(16),
    name        VARCHAR(64) NOT NULL,
    energy_type VARCHAR(16),
    sort_no     INT         NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX ux_energy_category_global ON energy_category (code) WHERE project_id IS NULL;
CREATE UNIQUE INDEX ux_energy_category_project ON energy_category (project_id, code)
    WHERE project_id IS NOT NULL;

-- 内置国家能耗监测导则分项（项目可在此基础上扩展）。
INSERT INTO energy_category (id, project_id, code, parent_code, name, energy_type, sort_no) VALUES
    (1, NULL, 'A', NULL, '照明插座用电', 'ELEC', 10),
    (2, NULL, 'A1', 'A', '照明用电', 'ELEC', 11),
    (3, NULL, 'A2', 'A', '插座用电', 'ELEC', 12),
    (4, NULL, 'B', NULL, '空调用电', 'ELEC', 20),
    (5, NULL, 'B1', 'B', '冷热站用电', 'ELEC', 21),
    (6, NULL, 'B2', 'B', '空调末端用电', 'ELEC', 22),
    (7, NULL, 'C', NULL, '动力用电', 'ELEC', 30),
    (8, NULL, 'C1', 'C', '电梯用电', 'ELEC', 31),
    (9, NULL, 'C2', 'C', '水泵用电', 'ELEC', 32),
    (10, NULL, 'D', NULL, '特殊用电', 'ELEC', 40),
    (11, NULL, 'D1', 'D', '厨房用电', 'ELEC', 41),
    (12, NULL, 'D2', 'D', '数据中心用电', 'ELEC', 42);

CREATE TABLE tenant (
    id         BIGINT       PRIMARY KEY,
    project_id BIGINT       NOT NULL,
    code       VARCHAR(32)  NOT NULL,
    name       VARCHAR(128) NOT NULL,
    contact    VARCHAR(64),
    area_m2    NUMERIC(14,2),
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted    BOOLEAN      NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX ux_tenant_code ON tenant (project_id, code) WHERE deleted = FALSE;

CREATE TABLE tenant_space (
    tenant_id  BIGINT NOT NULL,
    space_id   BIGINT NOT NULL,
    project_id BIGINT NOT NULL,
    PRIMARY KEY (tenant_id, space_id)
);

-- 2. 计量表与拓扑（不变量 5：parent_id 不允许形成环）。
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
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by         BIGINT,
    updated_by         BIGINT,
    version            INT          NOT NULL DEFAULT 0,
    deleted            BOOLEAN      NOT NULL DEFAULT FALSE,
    CONSTRAINT ck_meter_kind CHECK (meter_kind IN ('PHYSICAL', 'VIRTUAL')),
    CONSTRAINT ck_meter_energy CHECK (energy_type IN ('ELEC', 'WATER', 'GAS', 'COOLING', 'HEATING', 'STEAM')),
    CONSTRAINT ck_meter_target CHECK (
        (meter_kind = 'PHYSICAL' AND point_id IS NOT NULL)
        OR (meter_kind = 'VIRTUAL' AND formula IS NOT NULL))
);
CREATE UNIQUE INDEX ux_meter_code ON meter (project_id, code) WHERE deleted = FALSE;
-- 不变量 4：一个点位只能绑定一个 PHYSICAL 计量表。
CREATE UNIQUE INDEX ux_meter_point ON meter (point_id) WHERE point_id IS NOT NULL AND deleted = FALSE;
CREATE INDEX ix_meter_parent ON meter (project_id, parent_id);

-- 3. 倍率历史（不变量 6：生效区间不允许重叠，只能新增记录）。
CREATE TABLE meter_ratio_history (
    id             BIGINT       PRIMARY KEY,
    project_id     BIGINT       NOT NULL,
    meter_id       BIGINT       NOT NULL,
    ct_ratio       NUMERIC(12,4),
    pt_ratio       NUMERIC(12,4),
    multiplier     NUMERIC(12,4) NOT NULL,
    effective_from TIMESTAMPTZ  NOT NULL,
    effective_to   TIMESTAMPTZ,
    reason         VARCHAR(256),
    operator_id    BIGINT,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_ratio_window CHECK (effective_to IS NULL OR effective_to > effective_from),
    CONSTRAINT ck_ratio_positive CHECK (multiplier > 0)
);
CREATE INDEX ix_meter_ratio_meter ON meter_ratio_history (project_id, meter_id, effective_from DESC);

-- 4. 换表记录。
CREATE TABLE meter_replacement (
    id                  BIGINT      PRIMARY KEY,
    project_id          BIGINT      NOT NULL,
    meter_id            BIGINT      NOT NULL,
    replaced_at         TIMESTAMPTZ NOT NULL,
    old_final_reading   DOUBLE PRECISION NOT NULL,
    new_initial_reading DOUBLE PRECISION NOT NULL,
    operator_id         BIGINT,
    remark              VARCHAR(500),
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_meter_replacement_meter ON meter_replacement (project_id, meter_id, replaced_at DESC);

-- 5. 分摊规则（不变量 7：同表同一时段、同一 target_kind 的系数总和必须等于 1）。
CREATE TABLE meter_allocation (
    id             BIGINT       PRIMARY KEY,
    project_id     BIGINT       NOT NULL,
    meter_id       BIGINT       NOT NULL,
    target_kind    VARCHAR(16)  NOT NULL,
    target_id      VARCHAR(32)  NOT NULL,
    coefficient    NUMERIC(6,4) NOT NULL,
    effective_from TIMESTAMPTZ  NOT NULL,
    effective_to   TIMESTAMPTZ,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_allocation_kind CHECK (target_kind IN ('SPACE', 'TENANT', 'CATEGORY')),
    CONSTRAINT ck_allocation_coefficient CHECK (coefficient > 0 AND coefficient <= 1),
    CONSTRAINT ck_allocation_window CHECK (effective_to IS NULL OR effective_to > effective_from)
);
CREATE INDEX ix_meter_allocation_meter ON meter_allocation (project_id, meter_id, target_kind, effective_from);

-- 6. 碳排放因子（全局 + 项目覆盖）。
CREATE TABLE carbon_factor (
    id          BIGINT        PRIMARY KEY,
    project_id  BIGINT,
    energy_type VARCHAR(16)   NOT NULL,
    grid_region VARCHAR(32),
    year        INT           NOT NULL,
    factor      NUMERIC(10,6) NOT NULL,
    unit        VARCHAR(32)   NOT NULL,
    source      VARCHAR(256),
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_carbon_factor_positive CHECK (factor > 0)
);
CREATE UNIQUE INDEX ux_carbon_factor_global ON carbon_factor (energy_type, COALESCE(grid_region, ''), year)
    WHERE project_id IS NULL;
CREATE UNIQUE INDEX ux_carbon_factor_project ON carbon_factor (project_id, energy_type,
    COALESCE(grid_region, ''), year) WHERE project_id IS NOT NULL;

-- 7. 能耗权限码（api-design.md 第 2 节）
INSERT INTO iam_permission (id, code, module, resource, action, name) VALUES
    (6201, 'nrg:meter:read', 'nrg', 'meter', 'read', '查看计量表'),
    (6202, 'nrg:meter:write', 'nrg', 'meter', 'write', '维护计量表'),
    (6203, 'nrg:category:read', 'nrg', 'category', 'read', '查看能耗分项'),
    (6204, 'nrg:category:write', 'nrg', 'category', 'write', '维护能耗分项'),
    (6205, 'nrg:tenant:read', 'nrg', 'tenant', 'read', '查看租户'),
    (6206, 'nrg:tenant:write', 'nrg', 'tenant', 'write', '维护租户'),
    (6207, 'nrg:allocation:read', 'nrg', 'allocation', 'read', '查看分摊规则'),
    (6208, 'nrg:allocation:write', 'nrg', 'allocation', 'write', '维护分摊规则'),
    (6209, 'nrg:carbon:read', 'nrg', 'carbon', 'read', '查看碳排放因子'),
    (6210, 'nrg:carbon:write', 'nrg', 'carbon', 'write', '维护碳排放因子');
