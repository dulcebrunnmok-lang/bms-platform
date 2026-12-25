package com.bms.platform.energy.domain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 单表小时用量计算（energy-calculation.md 第 2~4 节）：
 * 整点边界读数 → 差值异常处理（换表、回零、抖动、倒走、跳变）→ 按时段倍率相乘。
 */
public final class MeterCalculation {

    public static final long HOUR_MILLIS = 3_600_000L;

    private MeterCalculation() {
    }

    /**
     * 计算参数。
     *
     * @param meterId        计量表 ID
     * @param rolloverValue  满量程（为空表示不检查回零）
     * @param maxHourlyUsage 每小时最大合理用量（按倍率后计；为空表示不检查）
     */
    public record Spec(long meterId, Double rolloverValue, Double maxHourlyUsage,
            List<MeterRatio> ratios, List<MeterReplacement> replacements) {
    }

    /**
     * 计算结果。
     *
     * @param hours          逐小时结果（按时间升序，缺失小时 usage 为 null）
     * @param boundaries     可确定的整点读数，键为小时起点毫秒
     * @param ratioVersionIds 区间内使用的倍率记录 ID
     * @param replacementIds  区间内换表记录 ID
     * @param anomalies       数据质量异常
     * @param startReading    期初读数
     * @param endReading      期末读数
     */
    public record Result(List<HourlyUsage> hours, Map<Long, Double> boundaries,
            List<Long> ratioVersionIds, List<Long> replacementIds,
            List<DataAnomaly> anomalies, Double startReading, Double endReading) {
    }

    public static Result calculate(Spec spec, List<MeterReading> readings, long fromMillis, long toMillis) {
        if (toMillis <= fromMillis || (toMillis - fromMillis) % HOUR_MILLIS != 0) {
            throw new IllegalArgumentException("计算区间必须按整小时对齐且非空");
        }
        List<MeterReading> sorted = new ArrayList<>(readings);
        sorted.sort(Comparator.comparingLong(MeterReading::tsMillis));
        List<MeterRatio> ratios = spec.ratios() == null ? List.of() : spec.ratios();
        List<MeterReplacement> replacements = spec.replacements() == null ? List.of() : spec.replacements();

        List<HourlyUsage> hours = new ArrayList<>();
        Map<Long, Double> boundaries = new LinkedHashMap<>();
        List<DataAnomaly> anomalies = new ArrayList<>();
        Double rEnd = BoundaryReadings.at(sorted, toMillis);
        if (rEnd != null) {
            boundaries.put(toMillis, rEnd);
        }
        for (long hour = fromMillis; hour < toMillis; hour += HOUR_MILLIS) {
            Double r0 = BoundaryReadings.at(sorted, hour);
            Double r1 = BoundaryReadings.at(sorted, hour + HOUR_MILLIS);
            if (r0 != null) {
                boundaries.put(hour, r0);
            }
            hours.add(calculateHour(spec, sorted, ratios, replacements, hour, r0, r1, anomalies));
        }

        Set<Long> ratioIds = new LinkedHashSet<>();
        for (MeterRatio ratio : ratios) {
            if (ratio.overlaps(fromMillis, toMillis)) {
                ratioIds.add(ratio.id());
            }
        }
        Set<Long> replacementIds = new LinkedHashSet<>();
        for (MeterReplacement replacement : replacements) {
            if (replacement.replacedAtMillis() >= fromMillis && replacement.replacedAtMillis() < toMillis) {
                replacementIds.add(replacement.id());
            }
        }
        return new Result(hours, boundaries, List.copyOf(ratioIds), List.copyOf(replacementIds),
                anomalies, boundaries.get(fromMillis), boundaries.get(toMillis));
    }

    private static HourlyUsage calculateHour(Spec spec, List<MeterReading> readings, List<MeterRatio> ratios,
            List<MeterReplacement> replacements, long hour, Double r0, Double r1, List<DataAnomaly> anomalies) {
        if (r0 == null || r1 == null) {
            return HourlyUsage.missingHour(hour);
        }
        double multiplier = multiplierAt(ratios, hour);
        double correction = 0;
        double delta;
        List<MeterReplacement> replacedInHour = replacements.stream()
                .filter(item -> item.replacedAtMillis() >= hour && item.replacedAtMillis() < hour + HOUR_MILLIS)
                .sorted(Comparator.comparingLong(MeterReplacement::replacedAtMillis))
                .toList();
        if (!replacedInHour.isEmpty()) {
            delta = replacementDelta(r0, r1, replacedInHour);
        } else {
            delta = r1 - r0;
            if (delta < 0 && spec.rolloverValue() != null && r0 - r1 > 0.5 * spec.rolloverValue()) {
                // 规则 2：回零
                correction = spec.rolloverValue();
            } else if (delta < 0 && Math.abs(delta) <= Math.max(0.01, 0.0001 * r0)) {
                // 规则 3：读数抖动
                correction = -delta;
            } else if (delta < 0) {
                // 规则 4：读数倒走
                anomalies.add(new DataAnomaly(DataAnomaly.READ_BACKWARDS, hour, delta));
                return HourlyUsage.missingHour(hour);
            }
        }
        if (spec.maxHourlyUsage() != null && delta * multiplier > spec.maxHourlyUsage()) {
            // 规则 5：读数跳变
            anomalies.add(new DataAnomaly(DataAnomaly.JUMP, hour, delta * multiplier));
            return HourlyUsage.missingHour(hour);
        }
        double usage = multipliedUsage(ratios, readings, hour, r0, r1, delta, correction);
        if (usage < 0) {
            anomalies.add(new DataAnomaly(DataAnomaly.READ_BACKWARDS, hour, usage));
            return HourlyUsage.missingHour(hour);
        }
        return HourlyUsage.measured(hour, usage);
    }

    /** 分段计算换表用量：(旧表最终读数 − R(H)) + (R(H+1) − 新表初始读数)。 */
    private static double replacementDelta(double r0, double r1, List<MeterReplacement> replacements) {
        double previous = r0;
        double delta = 0;
        for (MeterReplacement replacement : replacements) {
            delta += replacement.oldFinalReading() - previous;
            previous = replacement.newInitialReading();
        }
        return delta + (r1 - previous);
    }

    /**
     * 按时段倍率相乘（第 4 节）：倍率在小时中间变化时，在变化时刻插值把小时拆成两段。
     *
     * <p>若变化时刻无法插值，退化为整小时使用小时开始时的倍率。
     */
    private static double multipliedUsage(List<MeterRatio> ratios, List<MeterReading> readings, long hour,
            double r0, double r1, double delta, double correction) {
        List<Long> breakpoints = new ArrayList<>();
        breakpoints.add(hour);
        ratios.stream()
                .map(MeterRatio::fromMillis)
                .filter(instant -> instant > hour && instant < hour + HOUR_MILLIS)
                .sorted()
                .forEach(breakpoints::add);
        breakpoints.add(hour + HOUR_MILLIS);
        if (breakpoints.size() == 2) {
            return (delta + correction) * multiplierAt(ratios, hour);
        }
        double[] readingsAt = new double[breakpoints.size()];
        readingsAt[0] = r0;
        readingsAt[readingsAt.length - 1] = r1;
        for (int i = 1; i < breakpoints.size() - 1; i++) {
            Double reading = BoundaryReadings.at(readings, breakpoints.get(i));
            if (reading == null) {
                return (delta + correction) * multiplierAt(ratios, hour);
            }
            readingsAt[i] = reading;
        }
        double usage = 0;
        for (int i = 0; i < breakpoints.size() - 1; i++) {
            double segment = readingsAt[i + 1] - readingsAt[i];
            if (i == 0) {
                segment += correction;
            }
            usage += segment * multiplierAt(ratios, breakpoints.get(i));
        }
        return usage;
    }

    /** 该时刻生效的倍率；没有配置时按 1 处理。 */
    public static double multiplierAt(List<MeterRatio> ratios, long instantMillis) {
        if (ratios == null) {
            return 1;
        }
        for (MeterRatio ratio : ratios) {
            if (ratio.covers(instantMillis)) {
                return ratio.multiplier();
            }
        }
        return 1;
    }
}
