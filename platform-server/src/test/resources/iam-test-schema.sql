-- H2（MODE=PostgreSQL）集成测试用的 IAM 表结构，与 V202612241200__iam_init.sql 保持一致，
-- 但不包含 PostgreSQL 专有的触发器（触发器由 IamMigrationIT 在真实 PostgreSQL 上验证）。

DROP TABLE IF EXISTS iam_user;
DROP TABLE IF EXISTS iam_role;
DROP TABLE IF EXISTS iam_permission;
DROP TABLE IF EXISTS iam_user_role;
DROP TABLE IF EXISTS iam_role_permission;
DROP TABLE IF EXISTS iam_role_data_scope;
DROP TABLE IF EXISTS iam_auth_session;
DROP TABLE IF EXISTS iam_audit_log;

CREATE TABLE iam_user (
    id                  BIGINT       PRIMARY KEY,
    username            VARCHAR(64)  NOT NULL,
    display_name        VARCHAR(64),
    email               VARCHAR(128),
    phone               VARCHAR(32),
    password_hash       VARCHAR(100) NOT NULL,
    enabled             BOOLEAN      NOT NULL DEFAULT TRUE,
    failed_login_count  INT          NOT NULL DEFAULT 0,
    locked_until        TIMESTAMP WITH TIME ZONE,
    last_login_at       TIMESTAMP WITH TIME ZONE,
    password_changed_at TIMESTAMP WITH TIME ZONE,
    created_at          TIMESTAMP WITH TIME ZONE,
    updated_at          TIMESTAMP WITH TIME ZONE,
    created_by          BIGINT,
    updated_by          BIGINT,
    version             INT          NOT NULL DEFAULT 0,
    deleted             BOOLEAN      NOT NULL DEFAULT FALSE
);

CREATE TABLE iam_role (
    id          BIGINT      PRIMARY KEY,
    project_id  BIGINT      NOT NULL,
    code        VARCHAR(32) NOT NULL,
    name        VARCHAR(64) NOT NULL,
    description VARCHAR(256),
    created_at  TIMESTAMP WITH TIME ZONE,
    updated_at  TIMESTAMP WITH TIME ZONE,
    created_by  BIGINT,
    updated_by  BIGINT,
    version     INT         NOT NULL DEFAULT 0,
    deleted     BOOLEAN     NOT NULL DEFAULT FALSE
);

CREATE TABLE iam_permission (
    id       BIGINT      PRIMARY KEY,
    code     VARCHAR(64) NOT NULL,
    module   VARCHAR(16) NOT NULL,
    resource VARCHAR(32) NOT NULL,
    action   VARCHAR(16) NOT NULL,
    name     VARCHAR(64) NOT NULL
);

CREATE TABLE iam_user_role (
    user_id BIGINT NOT NULL,
    role_id BIGINT NOT NULL,
    PRIMARY KEY (user_id, role_id)
);

CREATE TABLE iam_role_permission (
    role_id         BIGINT      NOT NULL,
    permission_code VARCHAR(64) NOT NULL,
    PRIMARY KEY (role_id, permission_code)
);

CREATE TABLE iam_role_data_scope (
    id         BIGINT PRIMARY KEY,
    project_id BIGINT NOT NULL,
    role_id    BIGINT NOT NULL,
    space_id   BIGINT,
    created_at TIMESTAMP WITH TIME ZONE
);

CREATE TABLE iam_auth_session (
    id               BIGINT   PRIMARY KEY,
    user_id          BIGINT   NOT NULL,
    token_hash       CHAR(64) NOT NULL,
    issued_at        TIMESTAMP WITH TIME ZONE NOT NULL,
    expires_at       TIMESTAMP WITH TIME ZONE NOT NULL,
    used_at          TIMESTAMP WITH TIME ZONE,
    revoked_at       TIMESTAMP WITH TIME ZONE,
    revoked_reason   VARCHAR(32),
    replaced_by_hash CHAR(64)
);

CREATE TABLE iam_audit_log (
    id         BIGINT      PRIMARY KEY,
    project_id BIGINT,
    actor_id   BIGINT,
    action     VARCHAR(64) NOT NULL,
    target     VARCHAR(256),
    detail     TEXT,
    ip         VARCHAR(45),
    trace_id   VARCHAR(32),
    at         TIMESTAMP WITH TIME ZONE NOT NULL
);
