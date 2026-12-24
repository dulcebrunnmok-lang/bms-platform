package com.bms.platform.energy.app.view;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * 倍率历史视图。
 */
public record RatioView(long id, long meterId, BigDecimal ctRatio, BigDecimal ptRatio,
        BigDecimal multiplier, OffsetDateTime effectiveFrom, OffsetDateTime effectiveTo, String reason,
        Long operatorId, OffsetDateTime createdAt) {
}
