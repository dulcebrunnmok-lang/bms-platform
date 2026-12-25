package com.bms.platform.energy.domain;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * 当日生效的分摊规则（domain-model 8.4、energy-calculation.md 8.1）。
 *
 * @param meterId       计量表 ID
 * @param targetKind    SPACE / TENANT / CATEGORY
 * @param targetId      空间 ID、租户 ID 或分项编码
 * @param coefficient   分摊系数
 * @param effectiveFrom 生效开始（含）
 * @param effectiveTo   生效结束（不含），为空表示当前生效
 */
public record DimensionAllocation(long meterId, String targetKind, String targetId,
        BigDecimal coefficient, Instant effectiveFrom, Instant effectiveTo) {

    /** 在给定时刻是否生效（左闭右开）。 */
    public boolean effectiveAt(Instant at) {
        return !at.isBefore(effectiveFrom) && (effectiveTo == null || at.isBefore(effectiveTo));
    }
}
