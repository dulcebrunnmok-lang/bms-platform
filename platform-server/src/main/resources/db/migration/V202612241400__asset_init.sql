-- M02 资产初始化（T11）：项目元数据、空间树、逻辑设备、语义关系。
--
-- 说明：
-- 1. project 是租户根表（自身没有 project_id），已加入 bms.tenant.ignored-tables，
--    由 SQL 显式过滤；organization 表与项目 CRUD 尚无契约接口，本脚本只落地 /me 需要的项目元数据。
-- 2. space 使用物化路径 /101/205/（domain-model 4.3），子树查询用前缀匹配，不使用 ltree。
-- 3. markers 使用 VARCHAR(64)[]，tag_values / geometry 使用 JSONB（domain-model 3.7）。
-- 4. 不建外键：跨实体引用由应用层按 project_id 校验（领域不变量 8），
--    与 IAM 迁移保持一致，避免软删除与外键语义纠缠。

CREATE TABLE project (
    id            BIGINT       PRIMARY KEY,
    org_id        BIGINT,
    code          VARCHAR(32)  NOT NULL,
    name          VARCHAR(128) NOT NULL,
    timezone      VARCHAR(64)  NOT NULL DEFAULT 'Asia/Shanghai',
    latitude      NUMERIC(9, 6),
    longitude     NUMERIC(9, 6),
    climate_zone  VARCHAR(32),
    building_type VARCHAR(32),
    grid_region   VARCHAR(32),
    gross_area_m2 NUMERIC(12, 2),
    status        VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by    BIGINT,
    updated_by    BIGINT,
    version       INT          NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX ux_project_code ON project (code);

CREATE TABLE space (
    id           BIGINT       PRIMARY KEY,
    project_id   BIGINT       NOT NULL,
    parent_id    BIGINT,
    type         VARCHAR(16)  NOT NULL,
    code         VARCHAR(64)  NOT NULL,
    name         VARCHAR(128) NOT NULL,
    path         VARCHAR(512) NOT NULL,
    depth        SMALLINT     NOT NULL,
    sort_no      INT,
    area_m2      NUMERIC(12, 2),
    usage_type   VARCHAR(32),
    floor_no     INT,
    elevation_m  NUMERIC(8, 2),
    plan_file_id BIGINT,
    geometry     JSONB,
    bim_guid     VARCHAR(64),
    markers      VARCHAR(64)[],
    tag_values   JSONB,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by   BIGINT,
    updated_by   BIGINT,
    version      INT          NOT NULL DEFAULT 0,
    deleted      BOOLEAN      NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX ux_space_project_code ON space (project_id, code) WHERE deleted = FALSE;
CREATE INDEX ix_space_project_parent ON space (project_id, parent_id);
CREATE INDEX ix_space_project_path ON space (project_id, path varchar_pattern_ops);

CREATE TABLE equipment (
    id             BIGINT       PRIMARY KEY,
    project_id     BIGINT       NOT NULL,
    code           VARCHAR(64)  NOT NULL,
    name           VARCHAR(128) NOT NULL,
    equip_type     VARCHAR(32)  NOT NULL,
    template_id    BIGINT,
    space_id       BIGINT       NOT NULL,
    parent_id      BIGINT,
    vendor         VARCHAR(64),
    model          VARCHAR(64),
    serial_no      VARCHAR(64),
    rated_power_kw NUMERIC(10, 2),
    install_date   DATE,
    plan_x         NUMERIC(10, 2),
    plan_y         NUMERIC(10, 2),
    bim_guid       VARCHAR(64),
    markers        VARCHAR(64)[],
    tag_values     JSONB,
    brick_class    VARCHAR(128),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by     BIGINT,
    updated_by     BIGINT,
    version        INT          NOT NULL DEFAULT 0,
    deleted        BOOLEAN      NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX ux_equipment_project_code ON equipment (project_id, code) WHERE deleted = FALSE;
CREATE INDEX ix_equipment_project_space ON equipment (project_id, space_id);
CREATE INDEX ix_equipment_project_parent ON equipment (project_id, parent_id);
CREATE INDEX ix_equipment_markers ON equipment USING GIN (markers);

-- 语义关系：只存树结构以外的关系（domain-model 5.2），唯一约束见文档
CREATE TABLE entity_relation (
    id         BIGINT      PRIMARY KEY,
    project_id BIGINT      NOT NULL,
    src_kind   VARCHAR(16) NOT NULL,
    src_id     BIGINT      NOT NULL,
    rel_type   VARCHAR(32) NOT NULL,
    dst_kind   VARCHAR(16) NOT NULL,
    dst_id     BIGINT      NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    created_by BIGINT
);
CREATE UNIQUE INDEX ux_entity_relation ON entity_relation
    (project_id, src_kind, src_id, rel_type, dst_kind, dst_id);
CREATE INDEX ix_entity_relation_src ON entity_relation (project_id, src_kind, src_id);
CREATE INDEX ix_entity_relation_dst ON entity_relation (project_id, dst_kind, dst_id);

-- 资产模块权限码（api-design.md 第 2 节：{模块}:{资源}:{动作}）
INSERT INTO iam_permission (id, code, module, resource, action, name) VALUES
    (2001, 'ast:space:read',      'ast', 'space',     'read',  '查看空间'),
    (2002, 'ast:space:write',     'ast', 'space',     'write', '维护空间'),
    (2003, 'ast:equipment:read',  'ast', 'equipment', 'read',  '查看设备'),
    (2004, 'ast:equipment:write', 'ast', 'equipment', 'write', '维护设备'),
    (2005, 'ast:relation:read',   'ast', 'relation',  'read',  '查看语义关系'),
    (2006, 'ast:relation:write',  'ast', 'relation',  'write', '维护语义关系');
