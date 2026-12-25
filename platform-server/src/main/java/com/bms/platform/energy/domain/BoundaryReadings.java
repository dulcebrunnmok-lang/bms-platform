package com.bms.platform.energy.domain;

import java.time.Duration;
import java.util.List;

/**
 * 整点边界读数（energy-calculation.md 第 2 节）。
 *
 * <p>小时 H 的用量 = R(H+1) − R(H)；R(t) 用 t 前后最近的两个有效读数线性插值，
 * 从而保证相邻小时的用量首尾相接、总量等于期末减期初。
 */
public final class BoundaryReadings {

    /** 插值允许的最大读数间隔。 */
    public static final Duration MAX_INTERPOLATION_SPAN = Duration.ofHours(2);

    private BoundaryReadings() {
    }

    /**
     * 计算 t 时刻的读数。
     *
     * @param readings 有效读数，按时间升序
     * @return 读数；无法确定（缺前后读数、间隔过长或读数倒退）时返回 {@code null}
     */
    public static Double at(List<MeterReading> readings, long t) {
        if (readings == null || readings.isEmpty()) {
            return null;
        }
        int low = 0;
        int high = readings.size() - 1;
        int before = -1;
        while (low <= high) {
            int mid = (low + high) >>> 1;
            MeterReading reading = readings.get(mid);
            if (reading.tsMillis() <= t) {
                before = mid;
                low = mid + 1;
            } else {
                high = mid - 1;
            }
        }
        if (before < 0) {
            return null;
        }
        MeterReading left = readings.get(before);
        if (left.tsMillis() == t) {
            return left.value();
        }
        if (before + 1 >= readings.size()) {
            return null;
        }
        MeterReading right = readings.get(before + 1);
        long span = right.tsMillis() - left.tsMillis();
        if (span <= 0 || span > MAX_INTERPOLATION_SPAN.toMillis()) {
            return null;
        }
        if (right.value() < left.value()) {
            return null;
        }
        double ratio = (double) (t - left.tsMillis()) / (double) span;
        return left.value() + (right.value() - left.value()) * ratio;
    }
}
