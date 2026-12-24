package com.bms.platform.iam.web.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 创建/修改用户请求体（ID 一律以字符串传输，api-design.md 1）。
 */
public record UserUpsertRequest(
        @NotBlank @Size(max = 64) String username,
        @Size(max = 64) String displayName,
        @Email @Size(max = 128) String email,
        @Size(max = 32) String phone,
        @Size(max = 128) String password,
        Boolean enabled,
        List<String> roleIds,
        Integer version) {
}
