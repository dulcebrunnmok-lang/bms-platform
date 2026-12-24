package com.bms.platform.energy.app.view;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * 分摊规则视图。
 */
public record AllocationView(long id, long meterId, String targetKind, String targetId,
        BigDecimal coefficient, OffsetDateTime effectiveFrom, OffsetDateTime effectiveTo) {
}
