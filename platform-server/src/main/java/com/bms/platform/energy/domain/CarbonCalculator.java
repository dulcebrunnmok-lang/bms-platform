package com.bms.platform.energy.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 碳排放计算（energy-calculation.md 8.2）。
 *
 * <p>碳排放（kg）= 用量 × 排放因子；因子单位换算到 kg 后与用量（kWh、m³ 等）相乘。
 */
public final class CarbonCalculator {

    private CarbonCalculator() {
    }

    /**
     * 解析后的排放因子。
     *
     * @param value 因子数值
     * @param year  因子年份
     * @param unit  因子单位
     * @param stale 当年因子未发布，使用了往年因子
     */
    public record Factor(BigDecimal value, int year, String unit, boolean stale) {
    }

    /** 按因子单位换算后计算碳排放（kg）。 */
    public static BigDecimal carbonKg(BigDecimal usage, BigDecimal factor, String unit) {
        if (usage == null || factor == null) {
            return BigDecimal.ZERO;
        }
        return usage.multiply(toKgPerUnit(factor, unit)).setScale(4, RoundingMode.HALF_UP);
    }

    /**
     * 换算为“每单位能源的 kgCO₂”数值。
     *
     * <ul>
     *   <li>{@code gCO2/kWh}、{@code kgCO2/MWh}：除以 1000；</li>
     *   <li>{@code tCO2/MWh} 与 {@code kgCO2/kWh} 数值相同，直接使用。</li>
     * </ul>
     */
    public static BigDecimal toKgPerUnit(BigDecimal factor, String unit) {
        if (unit == null) {
            return factor;
        }
        String normalized = unit.trim().toLowerCase();
        if (normalized.equals("gco2/kwh") || normalized.equals("kgco2/mwh")) {
            return factor.divide(BigDecimal.valueOf(1000), 8, RoundingMode.HALF_UP);
        }
        return factor;
    }
}
