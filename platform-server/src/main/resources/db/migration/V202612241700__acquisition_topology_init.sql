-- M02 采集拓扑初始化（T14）：网关、通道、通信设备、设备自动发现、配置变更通知发件箱。
--
-- 说明：
-- 1. gateway.config_version 是领域不变量 9 的载体：该网关下通道、通信设备或点位的任何变更，
--    都必须在同一事务中 +1，并写入 gateway_config_notification（发件箱）。
-- 2. 发件箱的记录由配置下发执行器投递到 {项目编码}/{网关编码}/config（Retain，mqtt-protocol.md 第 6 节）。
--    平台服务端当前没有 MQTT 客户端（dev-conventions 2.1-5 只允许 control 发布指令主题），
--    因此本任务只落发件箱 + 进程内事件，实际投递在网关/MQTT 基础设施（T21）落地后接通。
-- 3. 采集拓扑是项目级配置，按项目权限控制，不按空间子树裁剪；删除网关/通道/通信设备前必须保证下级为空，
--    因此删除一律软删除。
-- 4. 网关身份由双向 TLS 客户端证书确定（domain-model 6.1、gateway.yaml），cert_fingerprint 为 SHA-256 十六进制。

CREATE TABLE gateway (
    id                     BIGINT       PRIMARY KEY,
    project_id             BIGINT       NOT NULL,
    code                   VARCHAR(32)  NOT NULL,
    name                   VARCHAR(128) NOT NULL,
    space_id               BIGINT,
    cert_fingerprint       VARCHAR(128),
    config_version         BIGINT       NOT NULL DEFAULT 1,
    applied_config_version BIGINT,
    sw_version             VARCHAR(32),
    last_seen_at           TIMESTAMPTZ,
    enabled                BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at             TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at             TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by             BIGINT,
    updated_by             BIGINT,
    version                INT          NOT NULL DEFAULT 0,
    deleted                BOOLEAN      NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX ux_gateway_project_code ON gateway (project_id, code) WHERE deleted = FALSE;
-- 一张客户端证书只能绑定一个网关（mTLS 身份识别）
CREATE UNIQUE INDEX ux_gateway_cert ON gateway (cert_fingerprint)
    WHERE cert_fingerprint IS NOT NULL AND deleted = FALSE;

CREATE TABLE channel (
    id         BIGINT       PRIMARY KEY,
    project_id BIGINT       NOT NULL,
    gateway_id BIGINT       NOT NULL,
    name       VARCHAR(128) NOT NULL,
    protocol   VARCHAR(32)  NOT NULL,
    params     JSONB        NOT NULL,
    enabled    BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by BIGINT,
    updated_by BIGINT,
    version    INT          NOT NULL DEFAULT 0,
    deleted    BOOLEAN      NOT NULL DEFAULT FALSE
);
CREATE INDEX ix_channel_gateway ON channel (project_id, gateway_id);

CREATE TABLE field_device (
    id             BIGINT       PRIMARY KEY,
    project_id     BIGINT       NOT NULL,
    channel_id     BIGINT       NOT NULL,
    name           VARCHAR(128) NOT NULL,
    address        JSONB        NOT NULL,
    vendor         VARCHAR(64),
    model          VARCHAR(64),
    default_poll_s INT,
    enabled        BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by     BIGINT,
    updated_by     BIGINT,
    version        INT          NOT NULL DEFAULT 0,
    deleted        BOOLEAN      NOT NULL DEFAULT FALSE
);
CREATE INDEX ix_field_device_channel ON field_device (project_id, channel_id);

CREATE TABLE discovery_request (
    id         BIGINT      PRIMARY KEY,
    project_id BIGINT      NOT NULL,
    gateway_id BIGINT      NOT NULL,
    channel_id BIGINT      NOT NULL,
    req_id     VARCHAR(64) NOT NULL,
    kind       VARCHAR(16) NOT NULL,
    params     JSONB,
    status     VARCHAR(16) NOT NULL DEFAULT 'REQUESTED',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX ux_discovery_request_req ON discovery_request (project_id, req_id);

CREATE TABLE discovery_result (
    id              BIGINT       PRIMARY KEY,
    project_id      BIGINT       NOT NULL,
    gateway_id      BIGINT       NOT NULL,
    req_id          VARCHAR(64)  NOT NULL,
    device_instance INT          NOT NULL,
    device_name     VARCHAR(128),
    objects         JSONB,
    adopted         BOOLEAN      NOT NULL DEFAULT FALSE,
    discovered_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_discovery_result_gateway ON discovery_result (project_id, gateway_id);
CREATE INDEX ix_discovery_result_req ON discovery_result (project_id, req_id);

CREATE TABLE gateway_config_notification (
    id             BIGINT       PRIMARY KEY,
    project_id     BIGINT       NOT NULL,
    gateway_id     BIGINT       NOT NULL,
    config_version BIGINT       NOT NULL,
    topic          VARCHAR(256) NOT NULL,
    payload        JSONB        NOT NULL,
    status         VARCHAR(16)  NOT NULL DEFAULT 'PENDING',
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    published_at   TIMESTAMPTZ
);
CREATE INDEX ix_gateway_config_notification_status
    ON gateway_config_notification (status, created_at);
CREATE INDEX ix_gateway_config_notification_gateway
    ON gateway_config_notification (project_id, gateway_id, config_version);

-- 资产模块权限码（api-design.md 第 2 节）
INSERT INTO iam_permission (id, code, module, resource, action, name) VALUES
    (2009, 'ast:gateway:read',  'ast', 'gateway', 'read',  '查看采集网关'),
    (2010, 'ast:gateway:write', 'ast', 'gateway', 'write', '维护采集网关与设备发现'),
    (2011, 'ast:channel:read',  'ast', 'channel', 'read',  '查看通道'),
    (2012, 'ast:channel:write', 'ast', 'channel', 'write', '维护通道'),
    (2013, 'ast:device:read',   'ast', 'device',  'read',  '查看通信设备'),
    (2014, 'ast:device:write',  'ast', 'device',  'write', '维护通信设备');
