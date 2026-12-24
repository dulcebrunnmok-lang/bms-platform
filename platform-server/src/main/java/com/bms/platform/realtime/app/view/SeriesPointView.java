package com.bms.platform.realtime.app.view;

/**
 * 曲线上的一个数据点（realtime.yaml 的 {@code [ts, value, quality]}）。
 */
public record SeriesPointView(long tsMillis, double value, int quality) {
}
