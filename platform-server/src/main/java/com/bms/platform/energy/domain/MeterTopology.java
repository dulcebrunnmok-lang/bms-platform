package com.bms.platform.energy.domain;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * 计量拓扑的汇总口径（energy-calculation.md 8.1）。
 *
 * <p>存在下级表（其它表的 {@code parent_id} 指向它）的表是“总表”，默认不参与分项汇总，
 * 只参与总分表平衡检查；叶子表与显式配置了分摊规则的表才参与汇总，从而避免总表与分表重复计算。
 */
public final class MeterTopology {

    private MeterTopology() {
    }

    /**
     * 判断某表是否参与维度汇总。
     *
     * @param hasChildren   是否存在下级表
     * @param hasAllocation 是否配置了分摊规则
     */
    public static boolean isSummaryMeter(boolean hasChildren, boolean hasAllocation) {
        return !hasChildren || hasAllocation;
    }

    /** 参与汇总的表 ID 集合，便于汇总任务直接使用。 */
    public static Set<Long> summaryMeterIds(Set<Long> meterIds, Function<Long, Long> parentOf,
            Set<Long> metersWithAllocation) {
        Set<Long> parents = new LinkedHashSet<>();
        for (Long meterId : meterIds) {
            Long parent = parentOf.apply(meterId);
            if (parent != null && meterIds.contains(parent)) {
                parents.add(parent);
            }
        }
        Set<Long> summary = new LinkedHashSet<>();
        for (Long meterId : meterIds) {
            boolean hasChildren = parents.contains(meterId);
            boolean hasAllocation = metersWithAllocation != null && metersWithAllocation.contains(meterId);
            if (isSummaryMeter(hasChildren, hasAllocation)) {
                summary.add(meterId);
            }
        }
        return summary;
    }

    /** 下级表按上级表分组（总分表平衡检查使用）。 */
    public static Map<Long, Set<Long>> childrenByParent(Map<Long, Long> parentById) {
        Map<Long, Set<Long>> children = new LinkedHashMap<>();
        parentById.forEach((meterId, parentId) -> {
            if (parentId != null) {
                children.computeIfAbsent(parentId, key -> new LinkedHashSet<>()).add(meterId);
            }
        });
        return children;
    }
}
