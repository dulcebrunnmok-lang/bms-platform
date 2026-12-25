package com.bms.platform.energy.app;

import com.bms.platform.asset.api.SpaceAreaLookup;
import com.bms.platform.energy.app.view.EnergyQueryView;
import com.bms.platform.energy.domain.DimensionSummaryCalculator;
import com.bms.platform.energy.domain.EnergyIndicators;
import com.bms.platform.energy.domain.EnergyQuality;
import com.bms.platform.energy.infra.entity.EnergySummaryEntity;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * 能耗指标（energy-calculation.md 8.3）：EUI、单位面积碳排放、同比 / 环比。
 *
 * <p>同比、环比对比的周期必须同样完整：任一方质量为 {@code INCOMPLETE} 时，
 * 指标附带“对比周期数据不完整”的提示（{@link EnergyQueryView.KpiItem#note()}）。
 */
@Service
public class EnergyKpiService {

    private static final String INCOMPLETE_NOTE = "对比周期数据不完整";

    private final EnergySummaryService summaryService;

    private final SpaceAreaLookup spaceAreaLookup;

    public EnergyKpiService(EnergySummaryService summaryService, SpaceAreaLookup spaceAreaLookup) {
        this.summaryService = summaryService;
        this.spaceAreaLookup = spaceAreaLookup;
    }

    public EnergyQueryView.Kpi kpi(long projectId, LocalDate from, LocalDate to) {
        List<EnergySummaryEntity> rows = projectRows(projectId, from, to);
        BigDecimal electricity = sum(rows, "ELEC", true);
        BigDecimal carbon = sum(rows, null, false);
        EnergyQuality electricityQuality = worst(rows, "ELEC");
        EnergyQuality carbonQuality = worst(rows, null);
        BigDecimal area = spaceAreaLookup.totalArea(projectId);

        List<EnergyQueryView.KpiItem> items = new ArrayList<>();
        items.add(new EnergyQueryView.KpiItem("ENERGY_USAGE", "用电量", electricity, "kWh",
                electricityQuality, null));
        items.add(new EnergyQueryView.KpiItem("CARBON", "碳排放", carbon, "kgCO2", carbonQuality, null));
        items.add(new EnergyQueryView.KpiItem("EUI", "单位面积用电量",
                area == null ? null : EnergyIndicators.ratio(electricity, area), "kWh/m2",
                electricityQuality, area == null ? "未配置建筑面积" : null));
        items.add(new EnergyQueryView.KpiItem("CARBON_INTENSITY", "单位面积碳排放",
                area == null ? null : EnergyIndicators.ratio(carbon, area), "kgCO2/m2",
                carbonQuality, area == null ? "未配置建筑面积" : null));

        appendComparison(items, "YOY_USAGE", "用电量同比", projectId, from, to,
                from.minusYears(1), to.minusYears(1), electricity, electricityQuality);
        long days = ChronoUnit.DAYS.between(from, to) + 1;
        appendComparison(items, "MOM_USAGE", "用电量环比", projectId, from, to,
                from.minusDays(days), from.minusDays(1), electricity, electricityQuality);
        return new EnergyQueryView.Kpi(items);
    }

    private void appendComparison(List<EnergyQueryView.KpiItem> items, String code, String name,
            long projectId, LocalDate from, LocalDate to, LocalDate compareFrom, LocalDate compareTo,
            BigDecimal current, EnergyQuality currentQuality) {
        List<EnergySummaryEntity> previousRows = projectRows(projectId, compareFrom, compareTo);
        BigDecimal previous = sum(previousRows, "ELEC", true);
        EnergyQuality previousQuality = worst(previousRows, "ELEC");
        EnergyIndicators.Comparison comparison = EnergyIndicators.compare(current, previous,
                currentQuality, previousQuality);
        items.add(new EnergyQueryView.KpiItem(code, name, comparison.changePct(), "%",
                EnergyQuality.worst(currentQuality, previousQuality),
                comparison.incomplete() ? INCOMPLETE_NOTE : null));
    }

    private List<EnergySummaryEntity> projectRows(long projectId, LocalDate from, LocalDate to) {
        return summaryService.rows(projectId, from, to).stream()
                .filter(row -> DimensionSummaryCalculator.PROJECT.equals(row.dimKind))
                .toList();
    }

    private static BigDecimal sum(List<EnergySummaryEntity> rows, String energyType, boolean usage) {
        BigDecimal total = BigDecimal.ZERO;
        for (EnergySummaryEntity row : rows) {
            if (energyType != null && !energyType.equals(row.energyType)) {
                continue;
            }
            total = total.add(usage ? row.usage : row.carbonKg);
        }
        return total;
    }

    private static EnergyQuality worst(List<EnergySummaryEntity> rows, String energyType) {
        EnergyQuality quality = null;
        for (EnergySummaryEntity row : rows) {
            if (energyType != null && !energyType.equals(row.energyType)) {
                continue;
            }
            quality = EnergyQuality.worst(quality, EnergyQuality.valueOf(row.quality));
        }
        return quality == null ? EnergyQuality.INCOMPLETE : quality;
    }
}
