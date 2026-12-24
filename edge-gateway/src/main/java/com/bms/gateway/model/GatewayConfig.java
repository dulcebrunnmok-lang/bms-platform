package com.bms.gateway.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;
import java.util.Map;

/**
 * 网关完整配置（contracts/openapi/gateway.yaml GatewayConfig）。
 *
 * <p>只包含 {@code enabled=true} 且属于本网关的通道、通信设备与点位。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GatewayConfig(
        GatewayInfo gateway,
        List<ChannelConfig> channels,
        List<FieldDeviceConfig> fieldDevices,
        List<PointConfig> points) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record GatewayInfo(Long id, String code, String name, long configVersion) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ChannelConfig(Long id, String name, String protocol, Map<String, Object> params) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record FieldDeviceConfig(Long id, Long channelId, String name, Map<String, Object> address,
            Integer defaultPollS) {
    }

    /**
     * 点位配置：地址、换算、死区、心跳、可写与写优先级（mqtt-protocol 第 6 节）。
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PointConfig(Long id, Long fieldDeviceId, String name, String valueType,
            Map<String, Object> address, Map<String, Object> transform, String unit, Integer precision,
            Double validMin, Double validMax, Map<String, Object> enumMap, String acquireMode, Integer pollS,
            Double storeDeadband, Integer heartbeatS, boolean writable, Integer writePriority, boolean enabled) {
    }
}
