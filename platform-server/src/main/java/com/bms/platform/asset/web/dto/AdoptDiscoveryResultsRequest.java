package com.bms.platform.asset.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

/**
 * 采纳设备发现结果请求体（contracts/openapi/assets.yaml {@code adoptDiscoveryResults}）。
 */
public record AdoptDiscoveryResultsRequest(
        @NotEmpty List<@NotBlank String> resultIds,
        @NotBlank String channelId) {
}
