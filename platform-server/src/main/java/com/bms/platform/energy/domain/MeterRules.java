package com.bms.platform.energy.domain;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/**
 * 计量领域不变量（domain-model 第 13 节）：
 * 4（ACCUM 点位、一点一表）、5（拓扑无环）、6（倍率区间不重叠）、7（分摊系数之和为 1）。
 */
public final class MeterRules {

    private MeterRules() {
    }

    /** 不变量 4：PHYSICAL 表只能绑定 ACCUM 点位。 */
    public static void requireAccumPoint(String pointValueType) {
        if (!"ACCUM".equals(pointValueType)) {
            throw new IllegalArgumentException("实体计量表必须绑定 ACCUM 类型的累计点位");
        }
    }

    /** 不变量 4：一个点位只能绑定一个计量表。 */
    public static void requirePointNotBound(boolean alreadyBound) {
        if (alreadyBound) {
            throw new IllegalArgumentException("该点位已绑定其它计量表，一个点位只能绑定一个表");
        }
    }

    /** 不变量 6：同一表的倍率生效区间不允许重叠。 */
    public static void requireNoRatioOverlap(List<Range> existing, OffsetDateTime from, OffsetDateTime to) {
        if (from == null) {
            throw new IllegalArgumentException("生效开始时间不能为空");
        }
        if (to != null && !to.isAfter(from)) {
            throw new IllegalArgumentException("生效结束时间必须晚于开始时间");
        }
        Range candidate = new Range(from, to);
        for (Range range : existing) {
            if (range.overlaps(candidate)) {
                throw new IllegalArgumentException("倍率生效区间与已有记录重叠，只能新增不重叠的区间");
            }
        }
    }

    /**
     * 不变量 7：同表同一时段、同一分摊维度下系数总和必须为 1。
     *
     * <p>创建时允许逐步配置，但任何时刻总和不能超过 1；达到 1 即视为配置完成。
     */
    public static void requireAllocationSum(BigDecimal existingSum, BigDecimal coefficient) {
        if (coefficient == null || coefficient.signum() <= 0 || coefficient.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException("分摊系数必须在 (0, 1] 之间");
        }
        BigDecimal sum = (existingSum == null ? BigDecimal.ZERO : existingSum).add(coefficient);
        if (sum.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException("同一时段、同一维度下的分摊系数总和不能超过 1");
        }
    }

    /** 不变量 5：计量拓扑不允许形成环。 */
    public static void requireNoCycle(long meterId, Long newParentId, Map<Long, Long> parentById) {
        if (newParentId == null) {
            return;
        }
        if (newParentId == meterId) {
            throw new IllegalArgumentException("计量表不能把自己设为上级表");
        }
        Long cursor = newParentId;
        int guard = 0;
        while (cursor != null) {
            if (cursor == meterId) {
                throw new IllegalArgumentException("计量拓扑不能形成环");
            }
            cursor = parentById.get(cursor);
            if (++guard > 10_000) {
                throw new IllegalArgumentException("计量拓扑层级异常，请检查上级表配置");
            }
        }
    }

    /**
     * 生效区间 [from, to)，{@code to} 为空表示当前生效。
     */
    public record Range(OffsetDateTime from, OffsetDateTime to) {

        public boolean overlaps(Range other) {
            return startsBeforeEnd(other) && other.startsBeforeEnd(this);
        }

        private boolean startsBeforeEnd(Range other) {
            return other.to == null || from.isBefore(other.to);
        }
    }
}
