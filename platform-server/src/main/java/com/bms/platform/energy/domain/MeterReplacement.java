package com.bms.platform.energy.domain;

/**
 * 换表记录（domain-model.md 8.3）。
 *
 * @param id                换表记录 ID（写入溯源）
 * @param replacedAtMillis  换表时刻
 * @param oldFinalReading   旧表最终读数
 * @param newInitialReading 新表初始读数
 */
public record MeterReplacement(long id, long replacedAtMillis, double oldFinalReading, double newInitialReading) {
}
