package com.bms.platform.asset.web.dto;

import com.bms.platform.asset.domain.ChannelProtocol;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Map;

/**
 * 创建/修改通道请求体（contracts/openapi/assets.yaml 的 ChannelUpsert）。
 */
public record ChannelUpsertRequest(
        @NotBlank String gatewayId,
        @NotBlank @Size(max = 128) String name,
        @NotNull ChannelProtocol protocol,
        @NotNull Map<String, Object> params,
        Boolean enabled) {
}
