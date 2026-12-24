package com.bms.platform.asset.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 创建/修改网关请求体（contracts/openapi/assets.yaml 的 GatewayUpsert）。
 */
public record GatewayUpsertRequest(
        @NotBlank @Pattern(regexp = "^[a-z0-9-]{2,32}$", message = "网关编码只能是小写字母、数字和连字符，长度 2~32")
        String code,
        @NotBlank @Size(max = 128) String name,
        String spaceId,
        @Size(max = 128) String certFingerprint,
        Boolean enabled,
        Integer version) {
}
