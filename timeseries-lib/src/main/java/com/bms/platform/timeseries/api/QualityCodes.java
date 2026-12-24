package com.bms.platform.timeseries.api;

/**
 * 质量码位掩码（domain-model.md 7.3）：16 位掩码，0 表示正常。
 */
public final class QualityCodes {

    public static final int GOOD = 0x0000;
    public static final int STALE = 0x0001;
    public static final int COMM_FAIL = 0x0002;
    public static final int OUT_OF_RANGE = 0x0004;
    public static final int BACKFILL = 0x0008;
    public static final int ESTIMATED = 0x0010;
    public static final int MANUAL = 0x0020;
    public static final int DEVICE_FAULT = 0x0040;
    public static final int OVERRIDDEN = 0x0080;
    public static final int CONFIG_ERROR = 0x0100;

    /** 不参与统计的位：STALE / COMM_FAIL / OUT_OF_RANGE / DEVICE_FAULT / CONFIG_ERROR。 */
    private static final int NOT_COUNTED_MASK = STALE | COMM_FAIL | OUT_OF_RANGE | DEVICE_FAULT | CONFIG_ERROR;

    private QualityCodes() {
    }

    /** 断线恢复后补传的数据（domain-model.md 10.4：需要进入重算队列）。 */
    public static boolean isBackfill(int quality) {
        return (quality & BACKFILL) != 0;
    }

    /** 是否参与降采样统计（domain-model.md 7.3 的“是否参与统计”列）。 */
    public static boolean isCounted(int quality) {
        return (quality & NOT_COUNTED_MASK) == 0;
    }

    /** 降采样流计算中需要排除的质量位掩码，供 SQL 生成复用。 */
    public static int notCountedMask() {
        return NOT_COUNTED_MASK;
    }
}
