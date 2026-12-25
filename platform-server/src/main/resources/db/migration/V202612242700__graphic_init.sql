-- M10 组态（T50）：domain-model 9.4、api-design M10。
-- 画面分草稿与发布内容：运行态只读取 published_content，发布时把草稿复制过去并递增版本。
CREATE TABLE graphic (
    id                BIGINT       PRIMARY KEY,
    project_id        BIGINT       NOT NULL,
    name              VARCHAR(128) NOT NULL,
    kind              VARCHAR(16)  NOT NULL,
    equip_type        VARCHAR(32),
    draft_content     JSONB,
    published_content JSONB,
    published_version INT          NOT NULL DEFAULT 0,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by        BIGINT,
    updated_by        BIGINT,
    version           INT          NOT NULL DEFAULT 0,
    deleted           BOOLEAN      NOT NULL DEFAULT FALSE,
    CONSTRAINT ck_graphic_kind CHECK (kind IN ('EQUIP_TEMPLATE', 'CUSTOM', 'FLOOR_PLAN')),
    -- 设备模板画面必须声明适用设备类型（domain-model 9.4：同类设备共用一张画面）。
    CONSTRAINT ck_graphic_template_equip CHECK (kind <> 'EQUIP_TEMPLATE' OR equip_type IS NOT NULL)
);
CREATE UNIQUE INDEX ux_graphic_name ON graphic (project_id, name) WHERE deleted = FALSE;
CREATE INDEX ix_graphic_kind ON graphic (project_id, kind);

-- 图元库：project_id 为空表示内置图元（T54），项目内可自定义。
CREATE TABLE symbol (
    id         BIGINT       PRIMARY KEY,
    project_id BIGINT,
    code       VARCHAR(64)  NOT NULL,
    name       VARCHAR(128) NOT NULL,
    category   VARCHAR(32),
    svg        TEXT         NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by BIGINT,
    updated_by BIGINT,
    version    INT          NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX ux_symbol_code_global ON symbol (code) WHERE project_id IS NULL;
CREATE UNIQUE INDEX ux_symbol_code_project ON symbol (project_id, code) WHERE project_id IS NOT NULL;

-- 上传文件（平面图、图片）：一期落本地磁盘（bms.graphic.file-dir），T71 前替换为 MinIO。
CREATE TABLE sys_file (
    id           BIGINT       PRIMARY KEY,
    project_id   BIGINT       NOT NULL,
    file_name    VARCHAR(256) NOT NULL,
    content_type VARCHAR(128) NOT NULL,
    size_bytes   BIGINT       NOT NULL,
    storage_path VARCHAR(512) NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by   BIGINT
);
CREATE INDEX ix_sys_file_project ON sys_file (project_id);

-- 组态与文件相关权限码（api-design.md 第 2 节）。
INSERT INTO iam_permission (id, code, module, resource, action, name) VALUES
    (6301, 'gfx:graphic:read', 'gfx', 'graphic', 'read', '查看组态画面'),
    (6302, 'gfx:graphic:write', 'gfx', 'graphic', 'write', '维护与发布组态画面'),
    (6303, 'gfx:symbol:read', 'gfx', 'symbol', 'read', '查看图元库'),
    (6304, 'gfx:symbol:write', 'gfx', 'symbol', 'write', '维护图元库'),
    (6305, 'gfx:file:upload', 'gfx', 'file', 'upload', '上传组态文件');
