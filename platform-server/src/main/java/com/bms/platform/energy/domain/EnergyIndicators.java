package com.bms.platform.energy.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 能耗指标计算（energy-calculation.md 8.3）。
 *
 * <p>同比、环比对比的周期必须同样完整：任一方为 {@link EnergyQuality#INCOMPLETE} 时，
 * 结果标记不完整，调用方需要向用户提示。
 */
public final class EnergyIndicators {

    private EnergyIndicators() {
    }

    /** 相除并保留 4 位小数；分母为空或为 0 时返回 {@code null}。 */
    public static BigDecimal ratio(BigDecimal numerator, BigDecimal denominator) {
        if (numerator == null || denominator == null || denominator.signum() == 0) {
            return null;
        }
        return numerator.divide(denominator, 4, RoundingMode.HALF_UP);
    }

    /** 变化百分比 =（本期 − 对比期）÷ 对比期 × 100；对比期为 0 时返回 {@code null}。 */
    public static BigDecimal changePct(BigDecimal current, BigDecimal previous) {
        if (current == null || previous == null || previous.signum() == 0) {
            return null;
        }
        return current.subtract(previous)
                .multiply(BigDecimal.valueOf(100))
                .divide(previous, 2, RoundingMode.HALF_UP);
    }

    /**
     * 同比 / 环比结果。
     *
     * @param current   本期值
     * @param previous  对比期值
     * @param changePct 变化百分比
     * @param incomplete 任一方数据不完整（或对比期无数据）
     */
    public record Comparison(BigDecimal current, BigDecimal previous, BigDecimal changePct,
            boolean incomplete) {
    }

    public static Comparison compare(BigDecimal current, BigDecimal previous,
            EnergyQuality currentQuality, EnergyQuality previousQuality) {
        boolean incomplete = current == null || previous == null
                || currentQuality == EnergyQuality.INCOMPLETE
                || previousQuality == EnergyQuality.INCOMPLETE;
        return new Comparison(current, previous, changePct(current, previous), incomplete);
    }
}
