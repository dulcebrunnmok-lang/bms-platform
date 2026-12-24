package com.bms.platform.iam.app.view;

import com.bms.platform.iam.api.DataScope;
import java.util.List;

/**
 * 角色视图：包含权限码与数据权限。
 */
public record RoleView(
        long id,
        String code,
        String name,
        String description,
        List<String> permissionCodes,
        List<DataScope> dataScopes,
        int version) {
}
