package com.bms.ingest.domain;

/**
 * 网关上行状态（mqtt-protocol.md 5.1、5.2）。
 *
 * <p>除 {@code state} 外全部可空：上线消息只带 state，心跳消息才带运行指标。
 */
public record GatewayStatus(
        String state,
        String reason,
        String swVer,
        Long appliedCfgVer,
        Long clockOffsetMs,
        Long uptimeS,
        Double cpuPct,
        Double memPct,
        Double diskPct,
        Long backlog,
        java.util.List<ChannelStatus> channels) {

    public static final String ONLINE = "ONLINE";
    public static final String OFFLINE = "OFFLINE";

    public boolean online() {
        return ONLINE.equals(state);
    }
}
