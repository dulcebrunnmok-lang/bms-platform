package com.bms.platform.asset.web.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Map;

/**
 * 创建/修改通信设备请求体（contracts/openapi/assets.yaml 的 FieldDeviceUpsert）。
 */
public record FieldDeviceUpsertRequest(
        @NotBlank String channelId,
        @NotBlank @Size(max = 128) String name,
        @NotNull Map<String, Object> address,
        @Size(max = 64) String vendor,
        @Size(max = 64) String model,
        @Min(1) Integer defaultPollS,
        Boolean enabled) {
}
