package com.bms.gateway.model;

/**
 * 一条点位采样（mqtt-protocol 4：{@code [pointId, ts, val, q]}）。
 */
public record PointSample(long pointId, long ts, Object value, int quality) {
}
