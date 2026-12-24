package com.bms.gateway.model;

import java.util.List;

/**
 * 网关状态心跳（mqtt-protocol 5.2）；OFFLINE 时 {@code reason} 为 {@code LWT} 或 {@code SHUTDOWN}。
 */
public record StatusBody(
        String state,
        String reason,
        String swVer,
        long appliedCfgVer,
        long clockOffsetMs,
        long uptimeS,
        double cpuPct,
        double memPct,
        double diskPct,
        long backlog,
        List<ChannelStatus> channels) {

    public static final String ONLINE = "ONLINE";

    public static final String OFFLINE = "OFFLINE";

    public static final String REASON_LWT = "LWT";

    public static final String REASON_SHUTDOWN = "SHUTDOWN";

    public record ChannelStatus(long id, String state, int devOk, int devFail, long pollCycleMs) {
    }
}
