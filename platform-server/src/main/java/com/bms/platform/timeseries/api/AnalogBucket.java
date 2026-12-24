package com.bms.platform.timeseries.api;

/**
 * 模拟量降采样桶（{@code st_analog_1m/15m/1h/1d}），只统计参与统计的质量码。
 *
 * @param tsMillis 窗口起始时间（Unix 毫秒）
 * @param avg      平均值
 * @param min      最小值
 * @param max      最大值
 * @param first    窗口内第一个有效值
 * @param last     窗口内最后一个有效值
 * @param count    有效点数
 */
public record AnalogBucket(long tsMillis, double avg, double min, double max, double first, double last, long count) {
}
