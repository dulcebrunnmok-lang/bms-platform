package com.bms.platform.iam.app.view;

import com.bms.platform.iam.api.ProjectInfo;
import java.util.List;

/**
 * /me 返回：当前用户、权限码与可访问的项目。
 */
public record CurrentUserView(long id, String username, String displayName, List<String> permissions,
        List<ProjectInfo> projects) {
}
