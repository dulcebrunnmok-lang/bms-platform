package com.bms.platform.iam.infra.entity;

/**
 * 角色-权限码关联的查询结果（复合主键表，只用于批量读取）。
 */
public class RolePermissionEntity {

    private Long roleId;

    private String permissionCode;

    public Long getRoleId() {
        return roleId;
    }

    public void setRoleId(Long roleId) {
        this.roleId = roleId;
    }

    public String getPermissionCode() {
        return permissionCode;
    }

    public void setPermissionCode(String permissionCode) {
        this.permissionCode = permissionCode;
    }
}
