package com.bms.platform.iam.api;

/**
 * 一期权限码常量（api-design.md 第 2 节：`{模块}:{资源}:{动作}`）。
 *
 * <p>权限码字典存于 {@code iam_permission} 表，新增权限码必须同时提供 Flyway 迁移脚本。
 */
public final class PermissionCodes {

    /** 查看用户。 */
    public static final String USER_READ = "iam:user:read";

    /** 维护用户（创建、修改、删除）。 */
    public static final String USER_WRITE = "iam:user:write";

    /** 查看角色。 */
    public static final String ROLE_READ = "iam:role:read";

    /** 维护角色、角色权限与数据权限。 */
    public static final String ROLE_WRITE = "iam:role:write";

    /** 查看审计日志。 */
    public static final String AUDIT_READ = "iam:audit:read";

    private PermissionCodes() {
    }
}
