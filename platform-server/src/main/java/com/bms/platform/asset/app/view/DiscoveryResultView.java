package com.bms.platform.asset.app.view;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/**
 * 设备自动发现结果（contracts/openapi/assets.yaml 的 DiscoveryResult）。
 */
public record DiscoveryResultView(
        Long id,
        String reqId,
        Integer deviceInstance,
        String deviceName,
        List<Map<String, Object>> objects,
        boolean adopted,
        OffsetDateTime discoveredAt) {
}
