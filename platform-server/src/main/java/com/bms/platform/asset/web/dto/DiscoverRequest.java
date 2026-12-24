package com.bms.platform.asset.web.dto;

import com.bms.platform.asset.domain.DiscoveryKind;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.Map;

/**
 * 发起设备自动发现请求体（contracts/openapi/assets.yaml {@code discoverGatewayDevices}）。
 */
public record DiscoverRequest(
        @NotBlank String channelId,
        @NotNull DiscoveryKind kind,
        Map<String, Object> params) {
}
