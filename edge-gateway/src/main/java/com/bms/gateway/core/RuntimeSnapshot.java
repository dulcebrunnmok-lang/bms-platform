package com.bms.gateway.core;

import com.bms.gateway.driver.DriverFactory;
import com.bms.gateway.driver.DriverPlugin;
import com.bms.gateway.driver.DriverRegistry;
import com.bms.gateway.model.ConfigAck;
import com.bms.gateway.model.GatewayConfig;
import com.bms.gateway.model.PointSample;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * 一份已生效配置的运行时快照。
 *
 * <p>配置切换采用“先完整构建新快照（含驱动连接），再原子替换引用，最后关闭旧快照”，
 * 因此采集线程看到的永远是完整配置，切换期间不中断采集。
 */
public final class RuntimeSnapshot implements AutoCloseable {

    private final GatewayConfig config;

    private final Map<Long, ChannelRuntime> channels;

    private final Map<Long, PointRuntime> points;

    private final Map<Long, ChannelRuntime> channelByPoint;

    private RuntimeSnapshot(GatewayConfig config, Map<Long, ChannelRuntime> channels,
            Map<Long, PointRuntime> points, Map<Long, ChannelRuntime> channelByPoint) {
        this.config = config;
        this.channels = channels;
        this.points = points;
        this.channelByPoint = channelByPoint;
    }

    public static RuntimeSnapshot build(GatewayConfig config, DriverRegistry registry, long now) {
        Map<Long, List<GatewayConfig.FieldDeviceConfig>> devicesByChannel = new HashMap<>();
        for (GatewayConfig.FieldDeviceConfig device : config.fieldDevices()) {
            devicesByChannel.computeIfAbsent(device.channelId(), key -> new ArrayList<>()).add(device);
        }
        Map<Long, List<GatewayConfig.PointConfig>> pointsByDevice = new HashMap<>();
        for (GatewayConfig.PointConfig point : config.points()) {
            pointsByDevice.computeIfAbsent(point.fieldDeviceId(), key -> new ArrayList<>()).add(point);
        }
        Map<Long, ChannelRuntime> channels = new HashMap<>();
        Map<Long, PointRuntime> pointRuntimes = new HashMap<>();
        Map<Long, ChannelRuntime> channelByPoint = new HashMap<>();
        List<DriverPlugin> opened = new ArrayList<>();
        try {
            for (GatewayConfig.ChannelConfig channel : config.channels()) {
                DriverFactory factory = registry.factory(channel.protocol())
                        .orElseThrow(() -> new ConfigValidator.RejectedException(List.of(
                                new ConfigAck.Error(null, "PROTOCOL_UNSUPPORTED", channel.protocol()))));
                List<GatewayConfig.FieldDeviceConfig> devices = devicesByChannel.getOrDefault(channel.id(),
                        List.of());
                List<GatewayConfig.PointConfig> channelPoints = new ArrayList<>();
                for (GatewayConfig.FieldDeviceConfig device : devices) {
                    channelPoints.addAll(pointsByDevice.getOrDefault(device.id(), List.of()));
                }
                DriverPlugin driver = factory.create();
                driver.open(channel, devices, channelPoints);
                opened.add(driver);
                ChannelRuntime runtime = new ChannelRuntime(channel, channelPoints, driver);
                runtime.scheduleNext(now);
                channels.put(channel.id(), runtime);
                for (GatewayConfig.PointConfig point : channelPoints) {
                    pointRuntimes.put(point.id(), new PointRuntime(point));
                    channelByPoint.put(point.id(), runtime);
                }
            }
        } catch (RuntimeException ex) {
            opened.forEach(DriverPlugin::close);
            throw ex;
        }
        return new RuntimeSnapshot(config, channels, pointRuntimes, channelByPoint);
    }

    public GatewayConfig config() {
        return config;
    }

    public long configVersion() {
        return config.gateway().configVersion();
    }

    public Collection<ChannelRuntime> channels() {
        return channels.values();
    }

    public PointRuntime point(long pointId) {
        return points.get(pointId);
    }

    /** 点位所属通道（控制执行时用于定位驱动）。 */
    public ChannelRuntime channelOf(long pointId) {
        return channelByPoint.get(pointId);
    }

    public int pointCount() {
        return points.size();
    }

    /** 对所有到期通道执行一轮采集，并把采样交给消费者（上报规则由消费者判断）。 */
    public void poll(long now, BiConsumer<ChannelRuntime, PointSample> consumer) {
        for (ChannelRuntime channel : channels.values()) {
            if (now < channel.nextPollAt()) {
                continue;
            }
            channel.scheduleNext(now + channel.pollIntervalMillis());
            for (PointSample sample : channel.poll(now)) {
                consumer.accept(channel, sample);
            }
        }
    }

    @Override
    public void close() {
        channels.values().forEach(ChannelRuntime::close);
    }
}
