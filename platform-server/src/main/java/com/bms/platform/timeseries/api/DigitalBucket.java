package com.bms.platform.timeseries.api;

/**
 * 开关量降采样桶（{@code st_digital_15m/1h}）。
 *
 * @param tsMillis 窗口起始时间（Unix 毫秒）
 * @param last     窗口内最后一个值
 * @param changes  窗口内变化次数
 */
public record DigitalBucket(long tsMillis, int last, int changes) {
}
