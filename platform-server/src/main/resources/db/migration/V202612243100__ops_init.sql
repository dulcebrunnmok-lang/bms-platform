-- M12 运维（T62）：网关状态、采集质量与服务健康权限码。
INSERT INTO iam_permission (id, code, module, resource, action, name) VALUES
    (6601, 'ops:gateway:read', 'ops', 'gateway', 'read', '查看网关状态'),
    (6602, 'ops:quality:read', 'ops', 'quality', 'read', '查看采集质量'),
    (6603, 'ops:health:read', 'ops', 'health', 'read', '查看服务健康');
