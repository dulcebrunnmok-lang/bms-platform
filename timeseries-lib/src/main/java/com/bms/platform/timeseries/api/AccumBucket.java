package com.bms.platform.timeseries.api;

/**
 * 累计量降采样桶（{@code st_accum_15m/1h}）。
 *
 * @param tsMillis 窗口起始时间（Unix 毫秒）
 * @param first    窗口内第一个读数
 * @param last     窗口内最后一个读数
 * @param min      最小值
 * @param max      最大值
 * @param count    有效点数
 */
public record AccumBucket(long tsMillis, double first, double last, double min, double max, long count) {
}
