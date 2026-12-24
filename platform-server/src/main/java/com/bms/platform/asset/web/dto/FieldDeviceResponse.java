package com.bms.platform.asset.web.dto;

import java.util.Map;

/**
 * 通信设备响应体（contracts/openapi/assets.yaml 的 FieldDevice）。
 */
public record FieldDeviceResponse(
        String id,
        String channelId,
        String name,
        Map<String, Object> address,
        String vendor,
        String model,
        Integer defaultPollS,
        boolean enabled) {
}
