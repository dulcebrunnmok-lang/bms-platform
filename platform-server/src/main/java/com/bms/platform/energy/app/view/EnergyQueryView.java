package com.bms.platform.energy.app.view;

import com.bms.platform.energy.domain.EnergyQuality;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/**
 * 能耗查询、指标、平衡与结算视图（contracts/openapi/energy.yaml）。
 */
public final class EnergyQueryView {

    private EnergyQueryView() {
    }

    /** 一个时间粒度上的维度用量（EnergyQueryResult.items[]）。 */
    public record Item(String dimId, OffsetDateTime statTime, BigDecimal usage, BigDecimal carbonKg,
            EnergyQuality quality, BigDecimal compareValue, BigDecimal compareRatio,
            boolean compareIncomplete) {
    }

    public record QueryResult(String unit, List<Item> items) {
    }

    /** 单表日结算（Settlement）。 */
    public record Settlement(String id, String meterId, LocalDate statDate, BigDecimal usage,
            EnergyQuality quality, BigDecimal validRatio, Map<String, Object> trace, int calcVersion,
            boolean adjusted, String adjustReason) {
    }

    public record SettlementPage(List<Settlement> items, long total, int page, int size) {
    }

    public record BalanceItem(String energyType, BigDecimal totalUsage, BigDecimal sumOfChildren,
            BigDecimal lossUsage, BigDecimal lossRate, EnergyQuality quality, boolean anomaly) {
    }

    public record Balance(List<BalanceItem> items) {
    }

    public record KpiItem(String code, String name, BigDecimal value, String unit,
            EnergyQuality quality, String note) {
    }

    public record Kpi(List<KpiItem> items) {
    }
}
