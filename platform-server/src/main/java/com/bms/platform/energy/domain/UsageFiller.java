package com.bms.platform.energy.domain;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * 缺失小时补齐（energy-calculation.md 5.1）。
 *
 * <p>缺失时段 [Ha, Hb) 的起止边界读数可确定时，总用量由能量守恒唯一确定，
 * 再按历史曲线（或平均）分配到各小时，并标记 {@link EnergyQuality#ESTIMATED}。
 * 缺失超过 {@code maxGapHours} 小时不自动补齐，保留缺失由人工处理。
 */
public final class UsageFiller {

    /** 补齐方法编码。 */
    public static final String METHOD_PROFILE = "PROFILE";

    public static final String METHOD_EVEN = "EVEN";

    private UsageFiller() {
    }

    /** 补齐的时段与所用方法，写入日结算溯源。 */
    public record FillWindow(long fromHourMillis, long toHourMillis, String method) {
    }

    public record FillResult(List<HourlyUsage> hours, List<FillWindow> windows, List<DataAnomaly> anomalies) {
    }

    public static FillResult fill(List<HourlyUsage> hours, Map<Long, Double> boundaries,
            List<MeterRatio> ratios, UsageProfile profile, int maxGapHours) {
        List<HourlyUsage> filled = new ArrayList<>(hours);
        List<FillWindow> windows = new ArrayList<>();
        List<DataAnomaly> anomalies = new ArrayList<>();
        int index = 0;
        while (index < filled.size()) {
            if (!filled.get(index).missing()) {
                index++;
                continue;
            }
            int start = index;
            while (index < filled.size() && filled.get(index).missing()) {
                index++;
            }
            int end = index;
            if (end >= filled.size()) {
                // 5.2：缺失时段之后还没有有效读数，暂时无法补齐
                break;
            }
            long from = filled.get(start).hourStartMillis();
            long to = filled.get(end).hourStartMillis();
            Double r0 = boundaries.get(from);
            Double r1 = boundaries.get(to);
            if (r0 == null || r1 == null) {
                continue;
            }
            int gapHours = end - start;
            if (gapHours > maxGapHours) {
                anomalies.add(new DataAnomaly(DataAnomaly.GAP_TOO_LONG, from, gapHours));
                continue;
            }
            double total = r1 - r0;
            if (total < 0) {
                anomalies.add(new DataAnomaly(DataAnomaly.READ_BACKWARDS, from, total));
                continue;
            }
            List<Long> hourStarts = new ArrayList<>(gapHours);
            for (int i = start; i < end; i++) {
                hourStarts.add(filled.get(i).hourStartMillis());
            }
            double[] weights = profile == null ? null : profile.weights(hourStarts);
            String method = METHOD_PROFILE;
            if (!usable(weights, gapHours)) {
                weights = new double[gapHours];
                Arrays.fill(weights, 1);
                method = METHOD_EVEN;
            }
            double sum = 0;
            for (double weight : weights) {
                sum += weight;
            }
            for (int i = start; i < end; i++) {
                double share = total * weights[i - start] / sum;
                double usage = share * MeterCalculation.multiplierAt(ratios, filled.get(i).hourStartMillis());
                filled.set(i, filled.get(i).estimated(usage));
            }
            windows.add(new FillWindow(from, to, method));
        }
        return new FillResult(filled, windows, anomalies);
    }

    private static boolean usable(double[] weights, int expected) {
        if (weights == null || weights.length != expected) {
            return false;
        }
        double sum = 0;
        for (double weight : weights) {
            if (weight < 0 || Double.isNaN(weight)) {
                return false;
            }
            sum += weight;
        }
        return sum > 0;
    }
}
