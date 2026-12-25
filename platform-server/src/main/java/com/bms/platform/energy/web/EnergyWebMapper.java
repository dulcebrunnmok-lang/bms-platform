package com.bms.platform.energy.web;

import com.bms.platform.energy.app.EnergyCommands;
import com.bms.platform.energy.app.EnergyQueryCommand;
import com.bms.platform.energy.app.view.AllocationView;
import com.bms.platform.energy.app.view.CarbonFactorView;
import com.bms.platform.energy.app.view.CategoryView;
import com.bms.platform.energy.app.view.EnergyQueryView;
import com.bms.platform.energy.app.view.MeterView;
import com.bms.platform.energy.app.view.RatioView;
import com.bms.platform.energy.app.view.ReplacementView;
import com.bms.platform.energy.app.view.TenantView;
import com.bms.platform.energy.web.dto.EnergyDtos;
import com.bms.platform.shared.error.BizException;

/**
 * 能耗模型的 web ↔ app 映射：ID 以字符串传输。
 */
final class EnergyWebMapper {

    private EnergyWebMapper() {
    }

    static EnergyCommands.MeterCommand toCommand(EnergyDtos.MeterRequest request) {
        return new EnergyCommands.MeterCommand(request.code(), request.name(), request.meterKind(),
                id(request.pointId(), "pointId"), request.formula(), request.energyType(), request.unit(),
                id(request.parentId(), "parentId"), request.categoryCode(),
                Boolean.TRUE.equals(request.isBilling()), request.rolloverValue(),
                request.maxHourlyUsage(), request.lossThresholdPct(),
                request.enabled() == null || request.enabled(), request.version());
    }

    static EnergyCommands.RatioCommand toCommand(EnergyDtos.RatioRequest request) {
        return new EnergyCommands.RatioCommand(request.ctRatio(), request.ptRatio(),
                request.multiplier(), request.effectiveFrom(), request.effectiveTo(), request.reason());
    }

    static EnergyCommands.ReplacementCommand toCommand(EnergyDtos.ReplacementRequest request) {
        return new EnergyCommands.ReplacementCommand(request.replacedAt(), request.oldFinalReading(),
                request.newInitialReading(), request.remark());
    }

    static EnergyCommands.CategoryCommand toCommand(EnergyDtos.CategoryRequest request) {
        return new EnergyCommands.CategoryCommand(request.code(), request.parentCode(), request.name(),
                request.energyType());
    }

    static EnergyCommands.TenantCommand toCommand(EnergyDtos.TenantRequest request) {
        return new EnergyCommands.TenantCommand(request.code(), request.name(), request.contact(),
                request.areaM2(), ids(request.spaceIds(), "spaceIds"));
    }

    static EnergyCommands.AllocationCommand toCommand(EnergyDtos.AllocationRequest request) {
        return new EnergyCommands.AllocationCommand(id(request.meterId(), "meterId"),
                request.targetKind(), request.targetId(), request.coefficient(),
                request.effectiveFrom(), request.effectiveTo());
    }

    static EnergyCommands.CarbonFactorCommand toCommand(EnergyDtos.CarbonFactorRequest request) {
        return new EnergyCommands.CarbonFactorCommand(request.energyType(), request.gridRegion(),
                request.year(), request.factor(), request.unit(), request.source());
    }

    static EnergyDtos.MeterResponse toResponse(MeterView view) {
        return new EnergyDtos.MeterResponse(text(view.id()), text(view.projectId()), view.code(),
                view.name(), view.meterKind(), text(view.pointId()), view.formula(), view.energyType(),
                view.unit(), text(view.parentId()), view.categoryCode(), view.billing(),
                view.rolloverValue(), view.maxHourlyUsage(), view.lossThresholdPct(), view.enabled(),
                view.version(), view.createdAt(), view.updatedAt());
    }

    static EnergyDtos.RatioResponse toResponse(RatioView view) {
        return new EnergyDtos.RatioResponse(text(view.id()), text(view.meterId()), view.ctRatio(),
                view.ptRatio(), view.multiplier(), view.effectiveFrom(), view.effectiveTo(),
                view.reason(), text(view.operatorId()));
    }

    static EnergyDtos.ReplacementResponse toResponse(ReplacementView view) {
        return new EnergyDtos.ReplacementResponse(text(view.id()), text(view.meterId()),
                view.replacedAt(), view.oldFinalReading(), view.newInitialReading(),
                text(view.operatorId()), view.remark());
    }

    static EnergyDtos.CategoryResponse toResponse(CategoryView view) {
        return new EnergyDtos.CategoryResponse(view.code(), view.parentCode(), view.name(),
                view.energyType(), text(view.projectId()));
    }

    static EnergyDtos.TenantResponse toResponse(TenantView view) {
        return new EnergyDtos.TenantResponse(text(view.id()), view.code(), view.name(), view.contact(),
                view.areaM2(), view.spaceIds().stream().map(EnergyWebMapper::text).toList());
    }

    static EnergyDtos.AllocationResponse toResponse(AllocationView view) {
        return new EnergyDtos.AllocationResponse(text(view.id()), text(view.meterId()),
                view.targetKind(), view.targetId(), view.coefficient(), view.effectiveFrom(),
                view.effectiveTo());
    }

    static EnergyDtos.CarbonFactorResponse toResponse(CarbonFactorView view) {
        return new EnergyDtos.CarbonFactorResponse(text(view.id()), text(view.projectId()),
                view.energyType(), view.gridRegion(), view.year(), view.factor(), view.unit(),
                view.source());
    }

    static EnergyQueryCommand toCommand(EnergyDtos.EnergyQueryRequest request) {
        return new EnergyQueryCommand(request.dimension(), request.dimensionIds(), request.energyType(),
                request.granularity(), request.from(), request.to(), request.compare());
    }

    static EnergyDtos.EnergyQueryResponse toResponse(EnergyQueryView.QueryResult view) {
        return new EnergyDtos.EnergyQueryResponse(view.unit(), view.items().stream()
                .map(item -> new EnergyDtos.EnergyQueryItem(item.dimId(), item.statTime(), item.usage(),
                        item.carbonKg(), item.quality().name(), item.compareValue(),
                        item.compareRatio(), item.compareIncomplete()))
                .toList());
    }

    static EnergyDtos.SettlementResponse toResponse(EnergyQueryView.Settlement view) {
        return new EnergyDtos.SettlementResponse(view.id(), view.meterId(), view.statDate(), view.usage(),
                view.quality().name(), view.validRatio(), view.trace(), view.calcVersion(),
                view.adjusted(), view.adjustReason());
    }

    static EnergyDtos.SettlementPageResponse toResponse(EnergyQueryView.SettlementPage view) {
        return new EnergyDtos.SettlementPageResponse(
                view.items().stream().map(EnergyWebMapper::toResponse).toList(), view.total(),
                view.page(), view.size());
    }

    static EnergyDtos.BalanceResponse toResponse(EnergyQueryView.Balance view) {
        return new EnergyDtos.BalanceResponse(view.items().stream()
                .map(item -> new EnergyDtos.BalanceItemResponse(item.energyType(), item.totalUsage(),
                        item.sumOfChildren(), item.lossUsage(), item.lossRate(),
                        item.quality().name(), item.anomaly()))
                .toList());
    }

    static EnergyDtos.KpiResponse toResponse(EnergyQueryView.Kpi view) {
        return new EnergyDtos.KpiResponse(view.items().stream()
                .map(item -> new EnergyDtos.KpiItemResponse(item.code(), item.name(), item.value(),
                        item.unit(), item.quality().name(), item.note()))
                .toList());
    }

    static Long id(String raw, String field) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException ex) {
            throw BizException.invalidArgument(field + " 必须是数字 ID");
        }
    }

    static long requireId(String raw, String field) {
        Long value = id(raw, field);
        if (value == null) {
            throw BizException.invalidArgument(field + " 不能为空");
        }
        return value;
    }

    private static java.util.List<Long> ids(java.util.List<String> raw, String field) {
        if (raw == null) {
            return java.util.List.of();
        }
        return raw.stream().map(value -> requireId(value, field)).toList();
    }

    private static String text(Long value) {
        return value == null ? null : value.toString();
    }

    private static String text(long value) {
        return Long.toString(value);
    }
}
