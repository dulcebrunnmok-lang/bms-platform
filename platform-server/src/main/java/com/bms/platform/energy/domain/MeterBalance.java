package com.bms.platform.energy.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 总分表平衡（energy-calculation.md 第 9 节）。
 *
 * <p>损耗量 = 上级表用量 − 下级表用量之和；损耗率 = 损耗量 ÷ 上级表用量。
 * 损耗率超过 {@code loss_threshold_pct} 或为负数时产生数据质量告警。
 */
public final class MeterBalance {

    private MeterBalance() {
    }

    /**
     * 计量拓扑节点。
     *
     * @param id           表 ID
     * @param parentId     上级表 ID，可为空
     * @param energyType   能源类型
     * @param thresholdPct 损耗率阈值（百分比）
     */
    public record MeterNode(long id, Long parentId, String energyType, BigDecimal thresholdPct) {
    }

    /** 一个上级表的平衡结果。 */
    public record Row(long parentMeterId, String energyType, BigDecimal parentUsage,
            BigDecimal childrenUsage, BigDecimal loss, BigDecimal lossPct, BigDecimal thresholdPct,
            EnergyQuality quality, boolean exceeded, boolean negative) {

        /** 是否产生数据质量告警。 */
        public boolean anomaly() {
            return exceeded || negative;
        }
    }

    /**
     * 检查所有存在下级表的上级表。
     */
    public static List<Row> check(List<MeterNode> meters, Map<Long, BigDecimal> usageByMeter,
            Map<Long, EnergyQuality> qualityByMeter) {
        Map<Long, MeterNode> nodes = new LinkedHashMap<>();
        Map<Long, Set<Long>> children = new LinkedHashMap<>();
        for (MeterNode node : meters) {
            nodes.put(node.id(), node);
            if (node.parentId() != null) {
                children.computeIfAbsent(node.parentId(), key -> new LinkedHashSet<>()).add(node.id());
            }
        }
        List<Row> rows = new ArrayList<>();
        for (Map.Entry<Long, Set<Long>> entry : children.entrySet()) {
            MeterNode parent = nodes.get(entry.getKey());
            if (parent == null) {
                continue;
            }
            BigDecimal parentUsage = usage(usageByMeter, parent.id());
            BigDecimal childrenUsage = BigDecimal.ZERO;
            EnergyQuality quality = qualityByMeter.get(parent.id());
            for (Long childId : entry.getValue()) {
                childrenUsage = childrenUsage.add(usage(usageByMeter, childId));
                quality = EnergyQuality.worst(quality, qualityByMeter.get(childId));
            }
            BigDecimal loss = parentUsage.subtract(childrenUsage);
            BigDecimal lossPct = parentUsage.signum() == 0 ? null
                    : loss.multiply(BigDecimal.valueOf(100)).divide(parentUsage, 2, RoundingMode.HALF_UP);
            BigDecimal threshold = parent.thresholdPct() == null ? new BigDecimal("5") : parent.thresholdPct();
            boolean exceeded = lossPct != null && lossPct.compareTo(threshold) > 0;
            boolean negative = loss.signum() < 0;
            rows.add(new Row(parent.id(), parent.energyType(), parentUsage, childrenUsage, loss, lossPct,
                    threshold, quality, exceeded, negative));
        }
        return rows;
    }

    private static BigDecimal usage(Map<Long, BigDecimal> usageByMeter, long meterId) {
        BigDecimal usage = usageByMeter.get(meterId);
        return usage == null ? BigDecimal.ZERO : usage;
    }
}
