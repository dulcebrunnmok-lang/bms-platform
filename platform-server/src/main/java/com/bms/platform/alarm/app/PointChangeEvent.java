package com.bms.platform.alarm.app;

/**
 * 点位变化事件（M05 发布的 {@code ev:pt:{projectId}} 记录）。
 */
public record PointChangeEvent(
        long pointId,
        Double value,
        long tsMillis,
        int quality) {
}
