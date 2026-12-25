package com.bms.platform.timeseries.api;

/**
 * 单表小时用量（domain-model.md 10.3：{@code st_energy_1h}）。
 *
 * @param hourStartMillis 小时起点（Unix 毫秒，与 UTC 整点对齐）
 * @param usage           已乘倍率、已处理回零与换表的小时用量
 * @param quality         质量码（见 {@link QualityCodes}）
 */
public record EnergyHour(long hourStartMillis, double usage, int quality) {
}
