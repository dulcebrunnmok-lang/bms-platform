-- M01 IAM 初始化（T10）：用户、角色、权限码、数据权限、会话、审计日志。
--
-- 说明：
-- 1. 表名加 `iam_` 前缀：`user` 是 PostgreSQL 关键字，直接使用需要每处加引号，容易出错。
-- 2. IAM 表全部加入 bms.tenant.ignored-tables，由 SQL 显式过滤 project_id：
--    登录、刷新阶段没有 X-Project-Id，多租户插件无法提供上下文；角色查询又需要跨项目（/me）。
-- 3. audit_log.detail 使用 TEXT 存 JSON 文本：该字段只回显、不参与查询与索引，
--    避免 JSONB 在测试库（H2）与 PostgreSQL 之间的类型差异。
-- 4. audit_log 的按月分区留待引入历史数据量后落地（当前只有单节点写入需求）。

CREATE TABLE iam_user (
    id                 BIGINT       PRIMARY KEY,
    username           VARCHAR(64)  NOT NULL,
    display_name       VARCHAR(64),
    email              VARCHAR(128),
    phone              VARCHAR(32),
    password_hash      VARCHAR(100) NOT NULL,
    enabled            BOOLEAN      NOT NULL DEFAULT TRUE,
    failed_login_count INT          NOT NULL DEFAULT 0,
    locked_until       TIMESTAMPTZ,
    last_login_at      TIMESTAMPTZ,
    password_changed_at TIMESTAMPTZ,
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by         BIGINT,
    updated_by         BIGINT,
    version            INT          NOT NULL DEFAULT 0,
    deleted            BOOLEAN      NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX ux_iam_user_username ON iam_user (lower(username));

CREATE TABLE iam_role (
    id          BIGINT      PRIMARY KEY,
    project_id  BIGINT      NOT NULL,
    code        VARCHAR(32) NOT NULL,
    name        VARCHAR(64) NOT NULL,
    description VARCHAR(256),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    created_by  BIGINT,
    updated_by  BIGINT,
    version     INT         NOT NULL DEFAULT 0,
    deleted     BOOLEAN     NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX ux_iam_role_project_code ON iam_role (project_id, code) WHERE deleted = FALSE;

-- 权限码字典（全局）：api-design.md 第 2 节 `{模块}:{资源}:{动作}`
CREATE TABLE iam_permission (
    id       BIGINT      PRIMARY KEY,
    code     VARCHAR(64) NOT NULL,
    module   VARCHAR(16) NOT NULL,
    resource VARCHAR(32) NOT NULL,
    action   VARCHAR(16) NOT NULL,
    name     VARCHAR(64) NOT NULL
);
CREATE UNIQUE INDEX ux_iam_permission_code ON iam_permission (code);

CREATE TABLE iam_user_role (
    user_id BIGINT NOT NULL,
    role_id BIGINT NOT NULL,
    PRIMARY KEY (user_id, role_id)
);
CREATE INDEX ix_iam_user_role_role ON iam_user_role (role_id);

CREATE TABLE iam_role_permission (
    role_id         BIGINT      NOT NULL,
    permission_code VARCHAR(64) NOT NULL,
    PRIMARY KEY (role_id, permission_code)
);

-- 数据权限：项目 + 空间子树根节点；space_id 为空表示整个项目
CREATE TABLE iam_role_data_scope (
    id         BIGINT      PRIMARY KEY,
    project_id BIGINT      NOT NULL,
    role_id    BIGINT      NOT NULL,
    space_id   BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX ux_iam_role_data_scope ON iam_role_data_scope (role_id, COALESCE(space_id, 0));
CREATE INDEX ix_iam_role_data_scope_project ON iam_role_data_scope (project_id);

-- 刷新令牌会话：每次刷新生成新会话行，旧行记录 used_at / replaced_by_hash，用于重用检测
CREATE TABLE iam_auth_session (
    id               BIGINT      PRIMARY KEY,
    user_id          BIGINT      NOT NULL,
    token_hash       CHAR(64)    NOT NULL,
    issued_at        TIMESTAMPTZ NOT NULL,
    expires_at       TIMESTAMPTZ NOT NULL,
    used_at          TIMESTAMPTZ,
    revoked_at       TIMESTAMPTZ,
    revoked_reason   VARCHAR(32),
    replaced_by_hash CHAR(64)
);
CREATE UNIQUE INDEX ux_iam_auth_session_token ON iam_auth_session (token_hash);
CREATE INDEX ix_iam_auth_session_user ON iam_auth_session (user_id);

-- 审计日志：只允许新增（触发器禁止 UPDATE/DELETE）
CREATE TABLE iam_audit_log (
    id         BIGINT      PRIMARY KEY,
    project_id BIGINT,
    actor_id   BIGINT,
    action     VARCHAR(64) NOT NULL,
    target     VARCHAR(256),
    detail     TEXT,
    ip         VARCHAR(45),
    trace_id   VARCHAR(32),
    at         TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_iam_audit_log_project ON iam_audit_log (project_id, id DESC);
CREATE INDEX ix_iam_audit_log_actor ON iam_audit_log (actor_id, id DESC);

CREATE OR REPLACE FUNCTION iam_audit_log_forbid_mutation() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'iam_audit_log 只允许新增，不允许修改或删除';
END;
$$;

CREATE TRIGGER trg_iam_audit_log_immutable
    BEFORE UPDATE OR DELETE ON iam_audit_log
    FOR EACH ROW EXECUTE FUNCTION iam_audit_log_forbid_mutation();

-- 一期权限码字典（后续模块在自己的迁移脚本中追加）
INSERT INTO iam_permission (id, code, module, resource, action, name) VALUES
    (1001, 'iam:user:read',   'iam', 'user',   'read',  '查看用户'),
    (1002, 'iam:user:write',  'iam', 'user',   'write', '维护用户'),
    (1003, 'iam:role:read',   'iam', 'role',   'read',  '查看角色'),
    (1004, 'iam:role:write',  'iam', 'role',   'write', '维护角色与权限'),
    (1005, 'iam:audit:read',  'iam', 'audit',  'read',  '查看审计日志');
