package com.bms.platform.energy.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

/**
 * 单表日结算结果（domain-model.md 8.6：{@code energy_settlement_daily}）。
 *
 * @param meterId   计量表 ID
 * @param statDate  项目时区下的日期
 * @param usage     日用量（已乘倍率，只统计已有小时）
 * @param quality   质量等级
 * @param validRatio 有效小时比例
 * @param trace     计算溯源（写入 JSONB）
 */
public record DailySettlement(long meterId, LocalDate statDate, double usage, EnergyQuality quality,
        BigDecimal validRatio, Map<String, Object> trace) {
}
