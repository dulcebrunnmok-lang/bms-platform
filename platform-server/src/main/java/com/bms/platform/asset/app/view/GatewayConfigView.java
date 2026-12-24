package com.bms.platform.asset.app.view;

import java.util.List;
import java.util.Map;

/**
 * 网关完整配置（contracts/openapi/gateway.yaml 的 GatewayConfig）。
 */
public record GatewayConfigView(
        GatewayInfo gateway,
        List<ChannelConfig> channels,
        List<FieldDeviceConfig> fieldDevices,
        List<PointConfig> points) {

    public record GatewayInfo(Long id, String code, String name, long configVersion) {
    }

    public record ChannelConfig(Long id, String name, String protocol, Map<String, Object> params) {
    }

    public record FieldDeviceConfig(Long id, Long channelId, String name, Map<String, Object> address,
            Integer defaultPollS) {
    }

    public record PointConfig(Long id, Long fieldDeviceId, String name, String valueType,
            Map<String, Object> address, Map<String, Object> transform, String unit, Integer precision,
            Double validMin, Double validMax, Map<String, Object> enumMap, String acquireMode, Integer pollS,
            Double storeDeadband, Integer heartbeatS, boolean writable, Integer writePriority, boolean enabled) {
    }
}
