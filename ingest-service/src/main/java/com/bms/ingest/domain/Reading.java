package com.bms.ingest.domain;

/**
 * 一条点位读数，对应 data 消息 {@code pts} 中的 {@code [pointId, ts, val, q]}（mqtt-protocol.md 4）。
 *
 * @param pointId 点位 ID
 * @param ts      设备侧采样时间（Unix 毫秒）
 * @param value   已换算的工程量；通讯失败时为 {@code null}
 * @param quality 网关侧质量码位掩码（不含平台补充的 STALE / OUT_OF_RANGE）
 */
public record Reading(long pointId, long ts, Double value, int quality) {
}
