-- H2（MODE=PostgreSQL）集成测试用的资产表结构，与 V202612241400__asset_init.sql 保持一致；
-- 不包含 PostgreSQL 专有的 GIN 索引与所有权限制。

DROP TABLE IF EXISTS entity_relation;
DROP TABLE IF EXISTS equipment;
DROP TABLE IF EXISTS space;
DROP TABLE IF EXISTS project;

CREATE TABLE project (
    id            BIGINT       PRIMARY KEY,
    org_id        BIGINT,
    code          VARCHAR(32)  NOT NULL,
    name          VARCHAR(128) NOT NULL,
    timezone      VARCHAR(64),
    latitude      NUMERIC(9, 6),
    longitude     NUMERIC(9, 6),
    climate_zone  VARCHAR(32),
    building_type VARCHAR(32),
    grid_region   VARCHAR(32),
    gross_area_m2 NUMERIC(12, 2),
    status        VARCHAR(16),
    created_at    TIMESTAMP WITH TIME ZONE,
    updated_at    TIMESTAMP WITH TIME ZONE,
    created_by    BIGINT,
    updated_by    BIGINT,
    version       INT
);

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
    markers      VARCHAR(64) ARRAY,
    tag_values   JSONB,
    created_at   TIMESTAMP WITH TIME ZONE,
    updated_at   TIMESTAMP WITH TIME ZONE,
    created_by   BIGINT,
    updated_by   BIGINT,
    version      INT          NOT NULL DEFAULT 0,
    deleted      BOOLEAN      NOT NULL DEFAULT FALSE
);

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
    markers        VARCHAR(64) ARRAY,
    tag_values     JSONB,
    brick_class    VARCHAR(128),
    created_at     TIMESTAMP WITH TIME ZONE,
    updated_at     TIMESTAMP WITH TIME ZONE,
    created_by     BIGINT,
    updated_by     BIGINT,
    version        INT          NOT NULL DEFAULT 0,
    deleted        BOOLEAN      NOT NULL DEFAULT FALSE
);

CREATE TABLE entity_relation (
    id         BIGINT      PRIMARY KEY,
    project_id BIGINT      NOT NULL,
    src_kind   VARCHAR(16) NOT NULL,
    src_id     BIGINT      NOT NULL,
    rel_type   VARCHAR(32) NOT NULL,
    dst_kind   VARCHAR(16) NOT NULL,
    dst_id     BIGINT      NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE,
    created_by BIGINT
);
