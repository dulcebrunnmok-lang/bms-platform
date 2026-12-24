package com.bms.platform.timeseries.api;

/**
 * 原始数据行（{@code bms_raw.st_analog/st_digital/st_accum}）。
 *
 * @param tsMillis  设备时间戳（Unix 毫秒）
 * @param value     值：开关量/枚举为整数（以 double 承载）
 * @param quality   质量码位掩码
 * @param rtsMillis 平台接收时间戳（Unix 毫秒）
 */
public record TsValue(long tsMillis, double value, int quality, long rtsMillis) {
}
