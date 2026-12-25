package com.bms.platform.energy.domain;

/**
 * 倍率生效区间 [from, to)，{@code to} 为空表示当前生效（domain-model.md 8.2、不变量 6）。
 */
public record MeterRatio(long id, double multiplier, long fromMillis, Long toMillis) {

    public boolean covers(long instantMillis) {
        return instantMillis >= fromMillis && (toMillis == null || instantMillis < toMillis);
    }

    public boolean overlaps(long from, long to) {
        return from < (toMillis == null ? Long.MAX_VALUE : toMillis) && fromMillis < to;
    }
}
