package com.bms.platform.energy.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/**
 * 能耗模型接口的请求/响应体（contracts/openapi/energy.yaml）。
 */
public final class EnergyDtos {

    private EnergyDtos() {
    }

    public record MeterRequest(
            @NotBlank String code,
            @NotBlank String name,
            @NotBlank String meterKind,
            String pointId,
            String formula,
            @NotBlank String energyType,
            @NotBlank String unit,
            String parentId,
            String categoryCode,
            Boolean isBilling,
            Double rolloverValue,
            Double maxHourlyUsage,
            BigDecimal lossThresholdPct,
            Boolean enabled,
            Integer version) {
    }

    public record MeterResponse(
            String id,
            String projectId,
            String code,
            String name,
            String meterKind,
            String pointId,
            String formula,
            String energyType,
            String unit,
            String parentId,
            String categoryCode,
            boolean isBilling,
            Double rolloverValue,
            Double maxHourlyUsage,
            BigDecimal lossThresholdPct,
            boolean enabled,
            int version,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt) {
    }

    public record MeterPage(List<MeterResponse> items, long total, int page, int size) {
    }

    public record MeterNodeResponse(MeterResponse meter, List<MeterNodeResponse> children) {
    }

    public record RatioRequest(
            BigDecimal ctRatio,
            BigDecimal ptRatio,
            @NotNull BigDecimal multiplier,
            @NotNull OffsetDateTime effectiveFrom,
            OffsetDateTime effectiveTo,
            @NotBlank String reason) {
    }

    public record RatioResponse(String id, String meterId, BigDecimal ctRatio, BigDecimal ptRatio,
            BigDecimal multiplier, OffsetDateTime effectiveFrom, OffsetDateTime effectiveTo,
            String reason, String operatorId) {
    }

    public record ReplacementRequest(
            @NotNull OffsetDateTime replacedAt,
            @NotNull Double oldFinalReading,
            @NotNull Double newInitialReading,
            String remark) {
    }

    public record ReplacementResponse(String id, String meterId, OffsetDateTime replacedAt,
            double oldFinalReading, double newInitialReading, String operatorId, String remark) {
    }

    public record CategoryRequest(@NotBlank String code, String parentCode, @NotBlank String name,
            String energyType) {
    }

    public record CategoryResponse(String code, String parentCode, String name, String energyType,
            String projectId) {
    }

    public record TenantRequest(@NotBlank String code, @NotBlank String name, String contact,
            BigDecimal areaM2, List<String> spaceIds) {
    }

    public record TenantResponse(String id, String code, String name, String contact, BigDecimal areaM2,
            List<String> spaceIds) {
    }

    public record AllocationRequest(String meterId, @NotBlank String targetKind,
            @NotBlank String targetId, @NotNull BigDecimal coefficient,
            @NotNull OffsetDateTime effectiveFrom, OffsetDateTime effectiveTo) {
    }

    public record AllocationResponse(String id, String meterId, String targetKind, String targetId,
            BigDecimal coefficient, OffsetDateTime effectiveFrom, OffsetDateTime effectiveTo) {
    }

    public record CarbonFactorRequest(@NotBlank String energyType, String gridRegion, int year,
            @NotNull BigDecimal factor, String unit, String source) {
    }

    public record CarbonFactorResponse(String id, String projectId, String energyType, String gridRegion,
            int year, BigDecimal factor, String unit, String source) {
    }

    public record CarbonImportRequest(@NotNull List<CarbonFactorRequest> factors) {
    }

    public record CarbonImportResponse(int imported) {
    }

    public record EnergyQueryRequest(
            @NotBlank String dimension,
            List<String> dimensionIds,
            @NotBlank String energyType,
            @NotBlank String granularity,
            @NotNull OffsetDateTime from,
            @NotNull OffsetDateTime to,
            String compare) {
    }

    public record EnergyQueryItem(String dimId, OffsetDateTime statTime, BigDecimal usage,
            BigDecimal carbonKg, String quality, BigDecimal compareValue, BigDecimal compareRatio,
            boolean compareIncomplete) {
    }

    public record EnergyQueryResponse(String unit, List<EnergyQueryItem> items) {
    }

    public record SettlementResponse(String id, String meterId, LocalDate statDate, BigDecimal usage,
            String quality, BigDecimal validRatio, Map<String, Object> trace, int calcVersion,
            boolean adjusted, String adjustReason) {
    }

    public record SettlementPageResponse(List<SettlementResponse> items, long total, int page, int size) {
    }

    public record SettlementAdjustRequest(@NotNull BigDecimal usage, @NotBlank String reason) {
    }

    public record RecalcRequest(List<String> meterIds, @NotNull LocalDate from, @NotNull LocalDate to) {
    }

    public record AsyncTaskRef(String taskId) {
    }

    public record BalanceItemResponse(String energyType, BigDecimal totalUsage, BigDecimal sumOfChildren,
            BigDecimal lossUsage, BigDecimal lossRate, String quality, boolean anomaly) {
    }

    public record BalanceResponse(List<BalanceItemResponse> items) {
    }

    public record KpiItemResponse(String code, String name, BigDecimal value, String unit, String quality,
            String note) {
    }

    public record KpiResponse(List<KpiItemResponse> items) {
    }

    public record TariffRequest(@NotBlank String energyType, @NotNull BigDecimal price, String currency,
            @NotNull OffsetDateTime effectiveFrom, OffsetDateTime effectiveTo, String note) {
    }

    public record TariffResponse(String id, String energyType, BigDecimal price, String currency,
            OffsetDateTime effectiveFrom, OffsetDateTime effectiveTo, String note, String createdBy) {
    }

    public record BillRowResponse(String meterId, String code, String name, String energyType,
            String unit, BigDecimal usage, BigDecimal price, BigDecimal amount) {
    }

    public record BillTotalResponse(String energyType, String unit, BigDecimal usage,
            BigDecimal amount) {
    }

    public record BillResponse(String month, List<BillRowResponse> rows,
            List<BillTotalResponse> totals, List<String> missingTariffMeters) {
    }
}
