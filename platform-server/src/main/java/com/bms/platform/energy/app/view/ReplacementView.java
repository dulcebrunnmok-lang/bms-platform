package com.bms.platform.energy.app.view;

import java.time.OffsetDateTime;

/**
 * 换表记录视图。
 */
public record ReplacementView(long id, long meterId, OffsetDateTime replacedAt, double oldFinalReading,
        double newInitialReading, Long operatorId, String remark, OffsetDateTime createdAt) {
}
