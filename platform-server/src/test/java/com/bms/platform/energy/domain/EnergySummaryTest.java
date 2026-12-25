package com.bms.platform.energy.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.bms.platform.energy.domain.DimensionSummaryCalculator.SummaryRow;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/**
 * T42 维度汇总、碳排放、指标与总分表平衡的领域规则。
 */
class EnergySummaryTest {

    private static final Instant DAY_START = Instant.parse("2024-12-31T16:00:00Z");

    @Test
    void dimensionTotalsShouldMatchProjectUsage() {
        List<MeterDailyUsage> meters = List.of(
                new MeterDailyUsage(1, "ELEC", "A", decimal("100"), EnergyQuality.COMPLETE),
                new MeterDailyUsage(2, "ELEC", null, decimal("50"), EnergyQuality.ESTIMATED));
        List<DimensionAllocation> allocations = List.of(
                new DimensionAllocation(1, "SPACE", "10", decimal("0.6"), DAY_START, null),
                new DimensionAllocation(1, "SPACE", "11", decimal("0.4"), DAY_START, null));

        List<SummaryRow> rows = DimensionSummaryCalculator.summarize("1", meters, allocations, DAY_START);

        assertThat(total(rows, DimensionSummaryCalculator.PROJECT)).isEqualByComparingTo("150");
        assertThat(total(rows, DimensionSummaryCalculator.SPACE)).isEqualByComparingTo("150");
        assertThat(total(rows, DimensionSummaryCalculator.TENANT)).isEqualByComparingTo("150");
        assertThat(total(rows, DimensionSummaryCalculator.CATEGORY)).isEqualByComparingTo("150");
        assertThat(row(rows, DimensionSummaryCalculator.SPACE, "10").usage()).isEqualByComparingTo("60");
        assertThat(row(rows, DimensionSummaryCalculator.SPACE, "11").usage()).isEqualByComparingTo("40");
        // 没有分摊规则的表计入未分配，保证维度总和守恒。
        assertThat(row(rows, DimensionSummaryCalculator.SPACE,
                DimensionSummaryCalculator.UNALLOCATED).usage()).isEqualByComparingTo("50");
        assertThat(row(rows, DimensionSummaryCalculator.PROJECT, "1").quality())
                .isEqualTo(EnergyQuality.ESTIMATED);
    }

    @Test
    void partialAllocationShouldGoToUnallocated() {
        List<MeterDailyUsage> meters = List.of(
                new MeterDailyUsage(1, "ELEC", null, decimal("100"), EnergyQuality.COMPLETE));
        List<DimensionAllocation> allocations = List.of(
                new DimensionAllocation(1, "SPACE", "10", decimal("0.7"), DAY_START, null));

        List<SummaryRow> rows = DimensionSummaryCalculator.summarize("1", meters, allocations, DAY_START);

        assertThat(row(rows, DimensionSummaryCalculator.SPACE, "10").usage()).isEqualByComparingTo("70");
        assertThat(row(rows, DimensionSummaryCalculator.SPACE,
                DimensionSummaryCalculator.UNALLOCATED).usage()).isEqualByComparingTo("30");
        assertThat(total(rows, DimensionSummaryCalculator.SPACE)).isEqualByComparingTo("100");
    }

    @Test
    void categoryAllocationShouldTakePrecedenceOverMeterCategory() {
        List<MeterDailyUsage> meters = List.of(
                new MeterDailyUsage(1, "ELEC", "A", decimal("80"), EnergyQuality.COMPLETE));
        List<DimensionAllocation> allocations = List.of(
                new DimensionAllocation(1, "CATEGORY", "B1", decimal("1"), DAY_START, null));

        List<SummaryRow> rows = DimensionSummaryCalculator.summarize("1", meters, allocations, DAY_START);

        assertThat(row(rows, DimensionSummaryCalculator.CATEGORY, "B1").usage()).isEqualByComparingTo("80");
        assertThat(rows.stream().filter(item -> "A".equals(item.dimId()))).isEmpty();
    }

    @Test
    void allocationOutsideDayShouldNotApply() {
        List<MeterDailyUsage> meters = List.of(
                new MeterDailyUsage(1, "ELEC", null, decimal("100"), EnergyQuality.COMPLETE));
        List<DimensionAllocation> allocations = List.of(
                new DimensionAllocation(1, "SPACE", "10", decimal("1"),
                        DAY_START.plusSeconds(86_400), null));

        List<SummaryRow> rows = DimensionSummaryCalculator.summarize("1", meters, allocations, DAY_START);

        assertThat(row(rows, DimensionSummaryCalculator.SPACE,
                DimensionSummaryCalculator.UNALLOCATED).usage()).isEqualByComparingTo("100");
    }

    @Test
    void carbonShouldConvertFactorUnits() {
        assertThat(CarbonCalculator.carbonKg(decimal("100"), decimal("0.5"), "tCO2/MWh"))
                .isEqualByComparingTo("50");
        assertThat(CarbonCalculator.carbonKg(decimal("100"), decimal("500"), "gCO2/kWh"))
                .isEqualByComparingTo("50");
    }

    @Test
    void comparisonShouldFlagIncompletePeriod() {
        EnergyIndicators.Comparison comparison = EnergyIndicators.compare(decimal("100"), decimal("90"),
                EnergyQuality.INCOMPLETE, EnergyQuality.COMPLETE);
        assertThat(comparison.incomplete()).isTrue();
        assertThat(comparison.changePct()).isEqualByComparingTo("11.11");

        assertThat(EnergyIndicators.compare(decimal("100"), null, EnergyQuality.COMPLETE,
                EnergyQuality.COMPLETE).incomplete()).isTrue();
    }

    @Test
    void balanceShouldDetectLossAndNegativeLoss() {
        List<MeterBalance.MeterNode> nodes = List.of(
                new MeterBalance.MeterNode(1, null, "ELEC", decimal("5")),
                new MeterBalance.MeterNode(2, 1L, "ELEC", decimal("5")),
                new MeterBalance.MeterNode(3, null, "ELEC", decimal("5")),
                new MeterBalance.MeterNode(4, 3L, "ELEC", decimal("5")));
        Map<Long, BigDecimal> usages = Map.of(1L, decimal("300"), 2L, decimal("200"),
                3L, decimal("100"), 4L, decimal("120"));
        Map<Long, EnergyQuality> quality = Map.of(1L, EnergyQuality.COMPLETE, 2L, EnergyQuality.COMPLETE,
                3L, EnergyQuality.COMPLETE, 4L, EnergyQuality.COMPLETE);

        List<MeterBalance.Row> rows = MeterBalance.check(nodes, usages, quality);

        MeterBalance.Row exceeded = rows.stream().filter(row -> row.parentMeterId() == 1).findFirst()
                .orElseThrow();
        assertThat(exceeded.loss()).isEqualByComparingTo("100");
        assertThat(exceeded.lossPct()).isEqualByComparingTo("33.33");
        assertThat(exceeded.anomaly()).isTrue();

        MeterBalance.Row negative = rows.stream().filter(row -> row.parentMeterId() == 3).findFirst()
                .orElseThrow();
        assertThat(negative.loss()).isEqualByComparingTo("-20");
        assertThat(negative.negative()).isTrue();
        assertThat(negative.anomaly()).isTrue();
    }

    private static BigDecimal total(List<SummaryRow> rows, String dimKind) {
        return rows.stream().filter(row -> dimKind.equals(row.dimKind()))
                .map(SummaryRow::usage)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static SummaryRow row(List<SummaryRow> rows, String dimKind, String dimId) {
        Map<String, SummaryRow> byId = rows.stream()
                .filter(row -> dimKind.equals(row.dimKind()))
                .collect(Collectors.toMap(SummaryRow::dimId, row -> row));
        assertThat(byId).containsKey(dimId);
        return byId.get(dimId);
    }

    private static BigDecimal decimal(String value) {
        return new BigDecimal(value);
    }
}
