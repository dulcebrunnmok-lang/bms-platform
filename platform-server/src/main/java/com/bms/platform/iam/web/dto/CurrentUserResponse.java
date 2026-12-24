package com.bms.platform.iam.web.dto;

import java.util.List;

/**
 * GET /me 响应体。
 */
public record CurrentUserResponse(String id, String username, String displayName, List<String> permissions,
        List<ProjectResponse> projects) {

    /** 可访问项目。 */
    public record ProjectResponse(String id, String code, String name) {
    }
}
