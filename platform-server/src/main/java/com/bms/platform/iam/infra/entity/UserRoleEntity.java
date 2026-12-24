package com.bms.platform.iam.infra.entity;

/**
 * 用户-角色关联的查询结果（复合主键表，只用于批量读取）。
 */
public class UserRoleEntity {

    private Long userId;

    private Long roleId;

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public Long getRoleId() {
        return roleId;
    }

    public void setRoleId(Long roleId) {
        this.roleId = roleId;
    }
}
