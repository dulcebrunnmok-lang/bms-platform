package com.bms.platform.energy.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 维度汇总（energy-calculation.md 8.1）。
 *
 * <p>规则：
 * <ul>
 *   <li>只汇总参与汇总的计量表（见 {@link MeterTopology}），避免总表与分表重复计算；</li>
 *   <li>按当日生效的分摊系数把单表用量分配到空间、租户、分项；</li>
 *   <li>没有分摊规则或系数不足 1 的剩余部分计入“未分配”，保证各维度总和与项目总用量一致；</li>
 *   <li>分项维度优先使用分摊规则，没有规则时使用表上直接配置的 {@code category_code}；</li>
 *   <li>质量等级取参与汇总的表中最差的一个。</li>
 * </ul>
 */
public final class DimensionSummaryCalculator {

    public static final String PROJECT = "PROJECT";

    public static final String SPACE = "SPACE";

    public static final String CATEGORY = "CATEGORY";

    public static final String TENANT = "TENANT";

    /** 没有配置分摊或系数不足 1 的剩余用量。 */
    public static final String UNALLOCATED = "UNALLOCATED";

    private DimensionSummaryCalculator() {
    }

    /** 一条维度汇总结果，对应 {@code energy_summary_daily} 的一行。 */
    public record SummaryRow(String dimKind, String dimId, String energyType, BigDecimal usage,
            EnergyQuality quality) {
    }

    /**
     * 汇总一天的用量。
     *
     * @param projectId   项目 ID（PROJECT 维度的 dimId）
     * @param meters      参与汇总的计量表日用量
     * @param allocations 当日生效的全部分摊规则
     * @param dayStart    项目时区当天 00:00（判断分摊规则是否生效）
     */
    public static List<SummaryRow> summarize(String projectId, List<MeterDailyUsage> meters,
            List<DimensionAllocation> allocations, Instant dayStart) {
        Accumulator accumulator = new Accumulator();
        Map<Long, List<DimensionAllocation>> byMeter = new LinkedHashMap<>();
        for (DimensionAllocation allocation : allocations) {
            if (allocation.effectiveAt(dayStart)) {
                byMeter.computeIfAbsent(allocation.meterId(), key -> new ArrayList<>()).add(allocation);
            }
        }
        for (MeterDailyUsage meter : meters) {
            accumulator.add(PROJECT, projectId, meter.energyType(), meter.usage(), meter.quality());
            List<DimensionAllocation> rules = byMeter.getOrDefault(meter.meterId(), List.of());
            allocate(accumulator, meter, rules, SPACE);
            allocate(accumulator, meter, rules, TENANT);
            allocateCategory(accumulator, meter, rules);
        }
        List<SummaryRow> rows = new ArrayList<>(accumulator.rows());
        rows.sort(Comparator.comparing(SummaryRow::dimKind).thenComparing(SummaryRow::dimId)
                .thenComparing(SummaryRow::energyType));
        return rows;
    }

    /** 空间、租户维度：按系数分配，剩余部分计入未分配。 */
    private static void allocate(Accumulator accumulator, MeterDailyUsage meter,
            List<DimensionAllocation> rules, String targetKind) {
        BigDecimal allocated = BigDecimal.ZERO;
        for (DimensionAllocation rule : rules) {
            if (!targetKind.equals(rule.targetKind())) {
                continue;
            }
            BigDecimal part = part(meter.usage(), rule.coefficient());
            allocated = allocated.add(part);
            accumulator.add(targetKind, rule.targetId(), meter.energyType(), part, meter.quality());
        }
        accumulateRemainder(accumulator, meter, allocated, targetKind);
    }

    /** 分项维度：分摊规则优先，其次表上的分项编码，都没有时计入未分配。 */
    private static void allocateCategory(Accumulator accumulator, MeterDailyUsage meter,
            List<DimensionAllocation> rules) {
        BigDecimal allocated = BigDecimal.ZERO;
        boolean hasRule = false;
        for (DimensionAllocation rule : rules) {
            if (!CATEGORY.equals(rule.targetKind())) {
                continue;
            }
            hasRule = true;
            BigDecimal part = part(meter.usage(), rule.coefficient());
            allocated = allocated.add(part);
            accumulator.add(CATEGORY, rule.targetId(), meter.energyType(), part, meter.quality());
        }
        if (hasRule) {
            accumulateRemainder(accumulator, meter, allocated, CATEGORY);
            return;
        }
        String categoryCode = meter.categoryCode();
        if (categoryCode != null && !categoryCode.isBlank()) {
            accumulator.add(CATEGORY, categoryCode, meter.energyType(), meter.usage(), meter.quality());
        } else {
            accumulator.add(CATEGORY, UNALLOCATED, meter.energyType(), meter.usage(), meter.quality());
        }
    }

    private static void accumulateRemainder(Accumulator accumulator, MeterDailyUsage meter,
            BigDecimal allocated, String targetKind) {
        BigDecimal remainder = meter.usage().subtract(allocated);
        if (remainder.signum() > 0) {
            accumulator.add(targetKind, UNALLOCATED, meter.energyType(), remainder, meter.quality());
        }
    }

    private static BigDecimal part(BigDecimal usage, BigDecimal coefficient) {
        if (coefficient == null || coefficient.signum() == 0) {
            return BigDecimal.ZERO;
        }
        return usage.multiply(coefficient).setScale(4, RoundingMode.HALF_UP);
    }

    /** 按 (维度, 取值, 能源类型) 累加用量并取最差质量。 */
    private static final class Accumulator {

        private final Map<String, SummaryRow> rows = new LinkedHashMap<>();

        void add(String dimKind, String dimId, String energyType, BigDecimal usage, EnergyQuality quality) {
            if (usage == null || usage.signum() == 0) {
                return;
            }
            String key = dimKind + "\u0000" + dimId + "\u0000" + energyType;
            SummaryRow existing = rows.get(key);
            if (existing == null) {
                rows.put(key, new SummaryRow(dimKind, dimId, energyType, usage, quality));
            } else {
                rows.put(key, new SummaryRow(dimKind, dimId, energyType, existing.usage().add(usage),
                        EnergyQuality.worst(existing.quality(), quality)));
            }
        }

        List<SummaryRow> rows() {
            return new ArrayList<>(rows.values());
        }
    }
}
