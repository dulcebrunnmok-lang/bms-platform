package com.bms.ingest.domain;

import java.util.List;

/**
 * 网关实时状态（domain-model 第 11 节）：Redis 哈希 {@code rt:gw:{gatewayId}} 的内容。
 *
 * @param lastSeenMillis 平台最后一次收到该网关消息的时间，离线判定依据（mqtt-protocol.md 5.2）
 */
public record GatewaySnapshot(
        long gatewayId,
        String state,
        String reason,
        long lastSeenMillis,
        Long appliedCfgVer,
        String swVer,
        Long clockOffsetMs,
        Long uptimeS,
        Double cpuPct,
        Double memPct,
        Double diskPct,
        Long backlog,
        List<ChannelStatus> channels) {

    public static final String REASON_TIMEOUT = "TIMEOUT";

    public boolean online() {
        return GatewayStatus.ONLINE.equals(state);
    }

    /** 心跳超时：保持最近一次在线指标，只把状态改为 OFFLINE。 */
    public GatewaySnapshot timedOut() {
        return new GatewaySnapshot(gatewayId, GatewayStatus.OFFLINE, REASON_TIMEOUT, lastSeenMillis,
                appliedCfgVer, swVer, clockOffsetMs, uptimeS, cpuPct, memPct, diskPct, backlog, channels);
    }
}
