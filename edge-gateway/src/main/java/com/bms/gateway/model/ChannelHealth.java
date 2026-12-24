package com.bms.gateway.model;

/**
 * 通道健康状态（mqtt-protocol 5.2 的 {@code channels[]}）。
 */
public record ChannelHealth(String state, int devOk, int devFail, long pollCycleMs) {

    public static final String OK = "OK";

    public static final String DEGRADED = "DEGRADED";

    public static final String FAILED = "FAILED";

    public static ChannelHealth ok(long pollCycleMs, int devices) {
        return new ChannelHealth(OK, devices, 0, pollCycleMs);
    }
}
