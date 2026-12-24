package com.bms.platform.realtime.domain;

import com.bms.platform.timeseries.api.AccumBucket;
import com.bms.platform.timeseries.api.AnalogBucket;

/**
 * 降采样聚合方式（api-design.md 3.1 的 {@code agg}），只在使用降采样数据时生效。
 *
 * <p>开关量只有“最后值”，累计量没有平均值列，因此按可用列降级。
 */
public enum Aggregation {

    AVG,
    MIN,
    MAX,
    FIRST,
    LAST;

    /** 解析请求参数；空值按 {@link #AVG}（与 api-design 3.1 的默认值一致）。 */
    public static Aggregation parse(String code) {
        if (code == null || code.isBlank()) {
            return AVG;
        }
        try {
            return valueOf(code.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("不支持的聚合方式：" + code);
        }
    }

    /** 取模拟量降采样桶的值。 */
    public double of(AnalogBucket bucket) {
        return switch (this) {
            case AVG -> bucket.avg();
            case MIN -> bucket.min();
            case MAX -> bucket.max();
            case FIRST -> bucket.first();
            case LAST -> bucket.last();
        };
    }

    /** 取累计量降采样桶的值；没有平均值列，{@link #AVG} 退化为最后值。 */
    public double of(AccumBucket bucket) {
        return switch (this) {
            case MIN -> bucket.min();
            case MAX -> bucket.max();
            case FIRST -> bucket.first();
            case AVG, LAST -> bucket.last();
        };
    }
}
