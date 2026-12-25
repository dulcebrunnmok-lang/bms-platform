-- T50 组态接口测试使用的 H2 结构（与 V202612242700__graphic_init.sql 一致），
-- 另附组态运行时解析需要的 equipment / point 子集（M02）。
DROP TABLE IF EXISTS graphic;
DROP TABLE IF EXISTS symbol;
DROP TABLE IF EXISTS sys_file;
DROP TABLE IF EXISTS point;
DROP TABLE IF EXISTS equipment;

CREATE TABLE graphic (
    id                BIGINT       PRIMARY KEY,
    project_id        BIGINT       NOT NULL,
    name              VARCHAR(128) NOT NULL,
    kind              VARCHAR(16)  NOT NULL,
    equip_type        VARCHAR(32),
    draft_content     JSONB,
    published_content JSONB,
    published_version INT          NOT NULL DEFAULT 0,
    created_at        TIMESTAMP WITH TIME ZONE,
    updated_at        TIMESTAMP WITH TIME ZONE,
    created_by        BIGINT,
    updated_by        BIGINT,
    version           INT          NOT NULL DEFAULT 0,
    deleted           BOOLEAN      NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX ux_graphic_name ON graphic (project_id, name);

CREATE TABLE symbol (
    id         BIGINT       PRIMARY KEY,
    project_id BIGINT,
    code       VARCHAR(64)  NOT NULL,
    name       VARCHAR(128) NOT NULL,
    category   VARCHAR(32),
    svg        TEXT         NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE,
    updated_at TIMESTAMP WITH TIME ZONE,
    created_by BIGINT,
    updated_by BIGINT,
    version    INT          NOT NULL DEFAULT 0
);

CREATE TABLE sys_file (
    id           BIGINT       PRIMARY KEY,
    project_id   BIGINT       NOT NULL,
    file_name    VARCHAR(256) NOT NULL,
    content_type VARCHAR(128) NOT NULL,
    size_bytes   BIGINT       NOT NULL,
    storage_path VARCHAR(512) NOT NULL,
    created_at   TIMESTAMP WITH TIME ZONE,
    created_by   BIGINT
);

CREATE TABLE equipment (
    id         BIGINT       PRIMARY KEY,
    project_id BIGINT       NOT NULL,
    code       VARCHAR(64)  NOT NULL,
    name       VARCHAR(128) NOT NULL,
    equip_type VARCHAR(32)  NOT NULL,
    space_id   BIGINT,
    deleted    BOOLEAN      NOT NULL DEFAULT FALSE
);

CREATE TABLE point (
    id           BIGINT      PRIMARY KEY,
    project_id   BIGINT      NOT NULL,
    code         VARCHAR(96) NOT NULL,
    name         VARCHAR(128) NOT NULL,
    equip_id     BIGINT,
    space_id     BIGINT,
    value_type   VARCHAR(16) NOT NULL,
    unit         VARCHAR(16),
    semantic_key VARCHAR(256),
    deleted      BOOLEAN     NOT NULL DEFAULT FALSE
);
