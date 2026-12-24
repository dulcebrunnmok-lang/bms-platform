package com.bms.platform.iam.web.dto;

import java.time.Instant;
import java.util.List;

/**
 * 用户响应体（id、roleIds 以字符串传输）。
 */
public record UserResponse(
        String id,
        String username,
        String displayName,
        String email,
        String phone,
        boolean enabled,
        List<String> roleIds,
        Instant lastLoginAt,
        Instant createdAt,
        Instant updatedAt,
        int version) {
}
