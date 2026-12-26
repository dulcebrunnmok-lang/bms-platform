-- M08 费率与账单：按能源类型维护单价（生效区间），并按月汇总计费表的结算用量出账。
--
-- 账单不落表：每次查询按“日结算 + 当时生效费率”实时计算，避免费率调整后需要回刷历史账单。
-- 分时电价需要小时级用量，日结算只有日总量，因此本期只支持单一单价。

CREATE TABLE energy_tariff (
    id             BIGINT        PRIMARY KEY,
    project_id     BIGINT        NOT NULL,
    energy_type    VARCHAR(16)   NOT NULL,
    price          NUMERIC(12,4) NOT NULL,
    currency       VARCHAR(8)    NOT NULL DEFAULT 'CNY',
    effective_from TIMESTAMPTZ   NOT NULL,
    effective_to   TIMESTAMPTZ,
    note           VARCHAR(200),
    created_by     BIGINT,
    created_at     TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ,
    CONSTRAINT ck_energy_tariff_price CHECK (price >= 0),
    CONSTRAINT ck_energy_tariff_range CHECK (effective_to IS NULL OR effective_to > effective_from)
);
CREATE INDEX ix_energy_tariff_project
    ON energy_tariff (project_id, energy_type, effective_from DESC);

INSERT INTO iam_permission (id, code, module, resource, action, name) VALUES
    (6215, 'nrg:tariff:read',  'nrg', 'tariff', 'read',  '查看费率与账单'),
    (6216, 'nrg:tariff:write', 'nrg', 'tariff', 'write', '维护能耗费率');

-- 已具备计量权限的角色自动获得费率权限，避免升级后无人可配置费率。
INSERT INTO iam_role_permission (role_id, permission_code)
SELECT role_id, 'nrg:tariff:read' FROM iam_role_permission
WHERE permission_code = 'nrg:meter:read'
ON CONFLICT DO NOTHING;

INSERT INTO iam_role_permission (role_id, permission_code)
SELECT role_id, 'nrg:tariff:write' FROM iam_role_permission
WHERE permission_code = 'nrg:meter:write'
ON CONFLICT DO NOTHING;
