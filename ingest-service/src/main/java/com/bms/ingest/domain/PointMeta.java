package com.bms.ingest.domain;

/**
 * 点位元数据（M04 校验与 STALE 判定所需的最小字段集）。
 *
 * <p>所有权由 {@code gatewayId} 决定：点位属于“字段设备 → 通道 → 网关”链路（domain-model 6）。
 *
 * @param pollS      采集周期（秒），可空；为空时只按 heartbeatS 判定超时
 * @param heartbeatS 心跳周期（秒），默认 900
 */
public record PointMeta(
        long pointId,
        long projectId,
        long gatewayId,
        com.bms.platform.timeseries.api.PointValueType valueType,
        Double validMin,
        Double validMax,
        Integer pollS,
        Integer heartbeatS,
        boolean enabled) {

    /** 心跳默认值（domain-model 7.1：heartbeat_s 默认 900 秒）。 */
    public static final int DEFAULT_HEARTBEAT_S = 900;

    /** 超出有效范围时返回 true（domain-model 7.1 的 valid_min / valid_max）。 */
    public boolean outOfRange(double value) {
        return (validMin != null && value < validMin) || (validMax != null && value > validMax);
    }

    /**
     * 超时判定阈值：{@code 2 × max(poll_s, heartbeat_s)}（domain-model 7.3 的 STALE 定义）。
     */
    public long staleTimeoutMillis() {
        int heartbeat = heartbeatS == null ? DEFAULT_HEARTBEAT_S : heartbeatS;
        int poll = pollS == null ? 0 : pollS;
        return 2000L * Math.max(poll, heartbeat);
    }
}
