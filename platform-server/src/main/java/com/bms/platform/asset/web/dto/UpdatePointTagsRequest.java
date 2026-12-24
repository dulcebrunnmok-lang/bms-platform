package com.bms.platform.asset.web.dto;

import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Map;

/**
 * 修改点位标签请求体（对应 contracts/openapi/assets.yaml 的 PUT /points/{id}/tags）。
 */
public record UpdatePointTagsRequest(
        @NotNull List<String> markers,
        Map<String, Object> tagValues) {
}
