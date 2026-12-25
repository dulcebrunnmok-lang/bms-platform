package com.bms.platform.energy.domain;

/**
 * 单个小时的计算结果。
 *
 * @param hourStartMillis 小时起点（Unix 毫秒）
 * @param usage           用量（已乘倍率）；{@code null} 表示该小时缺失
 * @param quality         质量等级
 */
public record HourlyUsage(long hourStartMillis, Double usage, EnergyQuality quality) {

    public boolean missing() {
        return usage == null;
    }

    public static HourlyUsage missingHour(long hourStartMillis) {
        return new HourlyUsage(hourStartMillis, null, EnergyQuality.INCOMPLETE);
    }

    public static HourlyUsage measured(long hourStartMillis, double usage) {
        return new HourlyUsage(hourStartMillis, usage, EnergyQuality.COMPLETE);
    }

    public HourlyUsage estimated(double value) {
        return new HourlyUsage(hourStartMillis, value, EnergyQuality.ESTIMATED);
    }
}
