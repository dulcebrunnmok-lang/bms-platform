package com.bms.platform.asset.web.dto;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/**
 * 设备自动发现结果响应体（contracts/openapi/assets.yaml 的 DiscoveryResult）。
 */
public record DiscoveryResultResponse(
        String id,
        String reqId,
        Integer deviceInstance,
        String deviceName,
        List<Map<String, Object>> objects,
        boolean adopted,
        OffsetDateTime discoveredAt) {
}
