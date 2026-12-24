package com.bms.platform.energy.app.view;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * 计量表视图（contracts/openapi/energy.yaml 的 Meter）。
 */
public record MeterView(
        long id,
        long projectId,
        String code,
        String name,
        String meterKind,
        Long pointId,
        String formula,
        String energyType,
        String unit,
        Long parentId,
        String categoryCode,
        boolean billing,
        Double rolloverValue,
        Double maxHourlyUsage,
        BigDecimal lossThresholdPct,
        boolean enabled,
        int version,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {
}
