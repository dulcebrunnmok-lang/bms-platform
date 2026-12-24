package com.bms.platform.iam.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 创建/修改角色请求体。
 */
public record RoleUpsertRequest(
        @NotBlank @Pattern(regexp = "^[a-z0-9-]{2,32}$", message = "角色编码为 2~32 位小写字母、数字或连字符")
        String code,
        @NotBlank @Size(max = 64) String name,
        @Size(max = 256) String description,
        Integer version) {
}
