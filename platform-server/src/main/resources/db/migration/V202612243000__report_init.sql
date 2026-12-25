-- M11 报表（T61）：报表模板、生成记录与报表文件导出。
-- 报表内容以 JSONB 保存（列与行），导出 Excel/PDF 时由应用渲染，避免依赖外部文件存储。

CREATE TABLE report_template (
    id         BIGINT       PRIMARY KEY,
    project_id BIGINT       NOT NULL,
    name       VARCHAR(128) NOT NULL,
    kind       VARCHAR(32)  NOT NULL,
    cron_expr  VARCHAR(64),
    enabled    BOOLEAN      NOT NULL DEFAULT TRUE,
    params     JSONB        NOT NULL DEFAULT '{}'::jsonb,
    created_by BIGINT,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by BIGINT,
    version    INT          NOT NULL DEFAULT 0,
    deleted    BOOLEAN      NOT NULL DEFAULT FALSE
);
CREATE INDEX ix_report_template_project ON report_template (project_id, kind);
CREATE UNIQUE INDEX ux_report_template_name ON report_template (project_id, name)
    WHERE deleted = FALSE;

CREATE TABLE report_record (
    id           BIGINT       PRIMARY KEY,
    project_id   BIGINT       NOT NULL,
    template_id  BIGINT,
    name         VARCHAR(160) NOT NULL,
    kind         VARCHAR(32)  NOT NULL,
    period_start DATE         NOT NULL,
    period_end   DATE         NOT NULL,
    status       VARCHAR(16)  NOT NULL DEFAULT 'PENDING',
    content      JSONB,
    error        VARCHAR(512),
    generated_at TIMESTAMPTZ,
    created_by   BIGINT,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_report_record_project ON report_record (project_id, created_at DESC);
CREATE INDEX ix_report_record_template ON report_record (template_id, period_start, period_end);

-- 报表权限码。
INSERT INTO iam_permission (id, code, module, resource, action, name) VALUES
    (6501, 'rpt:report:read', 'report', 'report', 'read', '查看报表'),
    (6502, 'rpt:report:generate', 'report', 'report', 'generate', '生成报表'),
    (6503, 'rpt:template:read', 'report', 'template', 'read', '查看报表模板'),
    (6504, 'rpt:template:write', 'report', 'template', 'write', '维护报表模板');
