package com.bms.platform.asset.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 按模板创建设备请求体（对应 contracts/openapi/assets.yaml 的 POST /equipments:from-template）。
 */
public record TemplateCreateRequest(
        @NotBlank String templateId,
        @NotBlank @Size(max = 64) String code,
        @NotBlank @Size(max = 128) String name,
        @NotBlank String spaceId,
        String parentId) {
}
