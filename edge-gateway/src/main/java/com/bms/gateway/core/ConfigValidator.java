package com.bms.gateway.core;

import com.bms.gateway.driver.DriverRegistry;
import com.bms.gateway.model.ConfigAck;
import com.bms.gateway.model.GatewayConfig;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 配置校验（mqtt-protocol 6：网关校验配置，失败保留旧配置）。
 *
 * <p>支持部分生效：单个点位配置错误时剔除该点位并返回 PARTIAL；
 * 网关信息或通道协议不受支持时整体 REJECTED。
 */
public final class ConfigValidator {

    private static final Set<String> VALUE_TYPES = Set.of("ANALOG", "DIGITAL", "ENUM", "ACCUM");

    public record Result(GatewayConfig config, List<ConfigAck.Error> errors) {

        public boolean partial() {
            return !errors.isEmpty();
        }
    }

    /** 配置整体不可用（保留旧配置）。 */
    public static final class RejectedException extends RuntimeException {

        private final transient List<ConfigAck.Error> errors;

        public RejectedException(List<ConfigAck.Error> errors) {
            super("配置被拒绝：" + errors);
            this.errors = List.copyOf(errors);
        }

        public List<ConfigAck.Error> errors() {
            return errors;
        }
    }

    public Result validate(GatewayConfig config, DriverRegistry registry) {
        List<ConfigAck.Error> errors = new ArrayList<>();
        if (config == null || config.gateway() == null || config.gateway().configVersion() <= 0) {
            throw new RejectedException(List.of(new ConfigAck.Error(null, "CONFIG_INVALID", "缺少网关信息")));
        }
        Map<Long, GatewayConfig.ChannelConfig> channelById = new java.util.HashMap<>();
        List<ConfigAck.Error> structuralErrors = new ArrayList<>();
        if (config.channels() != null) {
            for (GatewayConfig.ChannelConfig channel : config.channels()) {
                if (channel.id() == null) {
                    structuralErrors.add(new ConfigAck.Error(null, "CHANNEL_INVALID", "通道缺少 id"));
                    continue;
                }
                if (channel.protocol() == null || !registry.supports(channel.protocol())) {
                    structuralErrors.add(new ConfigAck.Error(null, "PROTOCOL_UNSUPPORTED",
                            "不支持的通道协议：" + channel.protocol()));
                    continue;
                }
                channelById.put(channel.id(), channel);
            }
        }
        Map<Long, GatewayConfig.FieldDeviceConfig> deviceById = new java.util.HashMap<>();
        if (config.fieldDevices() != null) {
            for (GatewayConfig.FieldDeviceConfig device : config.fieldDevices()) {
                if (device.id() == null || !channelById.containsKey(device.channelId())) {
                    structuralErrors.add(new ConfigAck.Error(null, "DEVICE_INVALID",
                            "通信设备所属通道不可用：" + device.id()));
                    continue;
                }
                deviceById.put(device.id(), device);
            }
        }
        if (!structuralErrors.isEmpty()) {
            throw new RejectedException(structuralErrors);
        }
        List<GatewayConfig.PointConfig> points = new ArrayList<>();
        Set<Long> pointIds = new HashSet<>();
        if (config.points() != null) {
            for (GatewayConfig.PointConfig point : config.points()) {
                String problem = validatePoint(point, deviceById, pointIds);
                if (problem == null) {
                    points.add(point);
                    pointIds.add(point.id());
                } else {
                    errors.add(new ConfigAck.Error(point == null ? null : point.id(), problem, problemMessage(problem)));
                }
            }
        }
        GatewayConfig accepted = new GatewayConfig(config.gateway(), List.copyOf(channelById.values()),
                List.copyOf(deviceById.values()), List.copyOf(points));
        return new Result(accepted, List.copyOf(errors));
    }

    private static String validatePoint(GatewayConfig.PointConfig point,
            Map<Long, GatewayConfig.FieldDeviceConfig> deviceById, Set<Long> pointIds) {
        if (point == null || point.id() == null) {
            return "POINT_INVALID";
        }
        if (pointIds.contains(point.id())) {
            return "POINT_DUPLICATE";
        }
        if (point.fieldDeviceId() == null || !deviceById.containsKey(point.fieldDeviceId())) {
            return "DEVICE_NOT_FOUND";
        }
        if (point.valueType() == null || !VALUE_TYPES.contains(point.valueType())) {
            return "VALUE_TYPE_INVALID";
        }
        if (point.storeDeadband() != null && point.storeDeadband() < 0) {
            return "DEADBAND_INVALID";
        }
        if (point.heartbeatS() != null && point.heartbeatS() <= 0) {
            return "HEARTBEAT_INVALID";
        }
        if (point.writable() && point.writePriority() != null
                && (point.writePriority() < 8 || point.writePriority() > 16)) {
            return "WRITE_PRIORITY_INVALID";
        }
        return null;
    }

    private static String problemMessage(String code) {
        return switch (code) {
            case "POINT_INVALID" -> "点位缺少 id";
            case "POINT_DUPLICATE" -> "点位 id 重复";
            case "DEVICE_NOT_FOUND" -> "点位所属通信设备不可用";
            case "VALUE_TYPE_INVALID" -> "点位值类型不合法";
            case "DEADBAND_INVALID" -> "store_deadband 不能为负";
            case "HEARTBEAT_INVALID" -> "heartbeat_s 必须大于 0";
            case "WRITE_PRIORITY_INVALID" -> "BACnet 写优先级必须介于 8 和 16 之间";
            default -> code;
        };
    }
}
