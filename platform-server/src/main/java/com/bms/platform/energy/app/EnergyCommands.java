package com.bms.platform.energy.app;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 能耗模型的写入命令。
 */
public final class EnergyCommands {

    private EnergyCommands() {
    }

    public record MeterCommand(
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
            Integer version) {
    }

    public record RatioCommand(BigDecimal ctRatio, BigDecimal ptRatio, BigDecimal multiplier,
            OffsetDateTime effectiveFrom, OffsetDateTime effectiveTo, String reason) {
    }

    public record ReplacementCommand(OffsetDateTime replacedAt, double oldFinalReading,
            double newInitialReading, String remark) {
    }

    public record AllocationCommand(Long meterId, String targetKind, String targetId,
            BigDecimal coefficient, OffsetDateTime effectiveFrom, OffsetDateTime effectiveTo) {
    }

    public record CategoryCommand(String code, String parentCode, String name, String energyType) {
    }

    public record TenantCommand(String code, String name, String contact, BigDecimal areaM2,
            List<Long> spaceIds) {
    }

    public record CarbonFactorCommand(String energyType, String gridRegion, int year, BigDecimal factor,
            String unit, String source) {
    }
}
