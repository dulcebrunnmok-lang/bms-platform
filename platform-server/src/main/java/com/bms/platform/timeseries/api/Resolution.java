package com.bms.platform.timeseries.api;

import java.time.Duration;

/**
 * 数据精度（domain-model.md 10.5）：查询时按时间范围自动选择，保证每条曲线不超过 2000 个点。
 */
public enum Resolution {

    /** 原始数据（bms_raw）。 */
    RAW,
    /** 1 分钟降采样。 */
    MINUTE_1(Duration.ofMinutes(1)),
    /** 15 分钟降采样。 */
    MINUTE_15(Duration.ofMinutes(15)),
    /** 1 小时降采样。 */
    HOUR_1(Duration.ofHours(1)),
    /** 1 天降采样（应用按时区计算）。 */
    DAY_1(Duration.ofDays(1));

    private static final Duration RAW_LIMIT = Duration.ofHours(6);
    private static final Duration MINUTE_1_LIMIT = Duration.ofDays(3);
    private static final Duration MINUTE_15_LIMIT = Duration.ofDays(31);
    private static final Duration YEAR_LIMIT = Duration.ofDays(365);

    private final Duration window;

    Resolution() {
        this.window = null;
    }

    Resolution(Duration window) {
        this.window = window;
    }

    /** 聚合窗口；{@link #RAW} 返回 null。 */
    public Duration window() {
        return window;
    }

    /**
     * 按查询时间范围自动选择精度（domain-model.md 10.5）：
     * ≤6 小时原始数据；≤3 天 1 分钟；≤31 天 15 分钟；≤1 年 1 小时；更长 1 天。
     */
    public static Resolution forRange(Duration range) {
        if (range.compareTo(RAW_LIMIT) <= 0) {
            return RAW;
        }
        if (range.compareTo(MINUTE_1_LIMIT) <= 0) {
            return MINUTE_1;
        }
        if (range.compareTo(MINUTE_15_LIMIT) <= 0) {
            return MINUTE_15;
        }
        if (range.compareTo(YEAR_LIMIT) <= 0) {
            return HOUR_1;
        }
        return DAY_1;
    }
}
