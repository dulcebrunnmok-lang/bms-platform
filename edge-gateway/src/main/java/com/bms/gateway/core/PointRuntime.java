package com.bms.gateway.core;

import com.bms.gateway.model.GatewayConfig;
import com.bms.gateway.model.PointSample;
import java.util.Objects;

/**
 * 点位运行时状态与上报决策（mqtt-protocol 4.1）。
 *
 * <ul>
 *   <li>ANALOG：变化超过 {@code store_deadband} 才上报，否则按心跳强制上报；</li>
 *   <li>DIGITAL / ENUM：值变化立即上报，否则按心跳；</li>
 *   <li>ACCUM：值变化时每个采集周期都上报，否则按心跳；</li>
 *   <li>质量码变化：立即上报。</li>
 * </ul>
 */
public final class PointRuntime {

    private static final int DEFAULT_HEARTBEAT_SECONDS = 900;

    private final GatewayConfig.PointConfig config;

    private Object lastReportedValue;

    private int lastReportedQuality = 0;

    private long lastReportAt;

    private boolean reported;

    public PointRuntime(GatewayConfig.PointConfig config) {
        this.config = config;
    }

    public GatewayConfig.PointConfig config() {
        return config;
    }

    public long pointId() {
        return config.id();
    }

    public boolean reported() {
        return reported;
    }

    public Object lastReportedValue() {
        return lastReportedValue;
    }

    /**
     * 接受一个采样并判断是否需要上报；返回 true 时内部状态已更新为“已上报”。
     */
    public boolean accept(PointSample sample, long now) {
        boolean report = decide(sample, now);
        if (report) {
            lastReportedValue = sample.value();
            lastReportedQuality = sample.quality();
            lastReportAt = now;
            reported = true;
        }
        return report;
    }

    private boolean decide(PointSample sample, long now) {
        if (!reported) {
            return true;
        }
        if (sample.quality() != lastReportedQuality) {
            return true;
        }
        if (now - lastReportAt >= heartbeatMillis()) {
            return true;
        }
        if ("ANALOG".equals(config.valueType())) {
            if (sample.value() == null || lastReportedValue == null) {
                return true;
            }
            double delta = Math.abs(number(sample.value()) - number(lastReportedValue));
            double deadband = config.storeDeadband() == null ? 0.0 : Math.max(0.0, config.storeDeadband());
            return delta > 0 && delta >= deadband;
        }
        return !Objects.equals(sample.value(), lastReportedValue);
    }

    private long heartbeatMillis() {
        int seconds = config.heartbeatS() == null || config.heartbeatS() <= 0
                ? DEFAULT_HEARTBEAT_SECONDS
                : config.heartbeatS();
        return seconds * 1000L;
    }

    private static double number(Object value) {
        return value instanceof Number number ? number.doubleValue() : Double.NaN;
    }
}
