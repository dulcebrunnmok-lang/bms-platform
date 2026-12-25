package com.bms.platform.energy.domain;

/**
 * 单个累计读数（倍率前）。
 *
 * @param tsMillis 设备时间（Unix 毫秒）
 * @param value    累计读数
 */
public record MeterReading(long tsMillis, double value) {
}
