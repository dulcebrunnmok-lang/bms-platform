package com.bms.platform.iam.app.view;

import java.time.Instant;
import java.util.List;

/**
 * 用户视图（web 层 DTO 的转换源，不直接暴露数据库实体）。
 */
public record UserView(
        long id,
        String username,
        String displayName,
        String email,
        String phone,
        boolean enabled,
        List<Long> roleIds,
        Instant lastLoginAt,
        Instant createdAt,
        Instant updatedAt,
        int version) {
}
