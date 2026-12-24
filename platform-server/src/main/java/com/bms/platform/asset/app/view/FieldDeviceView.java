package com.bms.platform.asset.app.view;

import java.util.Map;

/**
 * 通信设备视图（contracts/openapi/assets.yaml 的 FieldDevice）。
 */
public record FieldDeviceView(
        Long id,
        Long channelId,
        String name,
        Map<String, Object> address,
        String vendor,
        String model,
        Integer defaultPollS,
        boolean enabled) {
}
