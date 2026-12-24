package com.bms.platform.iam.web.dto;

import java.util.List;

/**
 * 角色响应体：包含权限码与数据权限。
 */
public record RoleResponse(
        String id,
        String code,
        String name,
        String description,
        List<String> permissionCodes,
        List<DataScopeResponse> dataScopes,
        int version) {
}
