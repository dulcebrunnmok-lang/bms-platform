package com.bms.platform.asset.app;

import java.util.Map;

/**
 * 通信设备创建/修改命令（contracts/openapi/assets.yaml 的 FieldDeviceUpsert）。
 */
public record FieldDeviceCommand(
        Long channelId,
        String name,
        Map<String, Object> address,
        String vendor,
        String model,
        Integer defaultPollS,
        Boolean enabled) {
}
