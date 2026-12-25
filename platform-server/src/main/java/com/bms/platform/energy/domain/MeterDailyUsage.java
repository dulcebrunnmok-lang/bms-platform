package com.bms.platform.energy.domain;

import java.math.BigDecimal;

/**
 * 参与维度汇总的单表日用量（energy-calculation.md 8.1）。
 *
 * @param meterId      计量表 ID
 * @param energyType   能源类型
 * @param categoryCode 表上直接配置的分项编码，可为空
 * @param usage        日用量
 * @param quality      日结算质量等级
 */
public record MeterDailyUsage(long meterId, String energyType, String categoryCode, BigDecimal usage,
        EnergyQuality quality) {
}
