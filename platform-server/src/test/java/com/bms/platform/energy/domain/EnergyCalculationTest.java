package com.bms.platform.energy.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * T41 验收：energy-calculation.md 第 12 节中不依赖数据库的用例
 * （1~9、11、12、14）以及公式解析与循环引用检查。
 */
class EnergyCalculationTest {

    private static final long HOUR = 3_600_000L;

    private static final long T0 = Instant.parse("2025-01-01T00:00:00Z").toEpochMilli();

    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");

    private static MeterCalculation.Spec spec(Double rollover, Double maxHourly, List<MeterRatio> ratios,
            List<MeterReplacement> replacements) {
        return new MeterCalculation.Spec(1L, rollover, maxHourly, ratios, replacements);
    }

    private static MeterCalculation.Spec spec() {
        return spec(null, null, List.of(), List.of());
    }

    private static List<MeterReading> hourlyReadings(double start, double step, int hours) {
        List<MeterReading> readings = new ArrayList<>();
        for (int i = 0; i <= hours; i++) {
            readings.add(new MeterReading(T0 + i * HOUR, start + i * step));
        }
        return readings;
    }

    /** 用例 1：正常读数（每 15 分钟一个），各小时用量之和 = 期末读数 − 期初读数。 */
    @Test
    void case1_quarterHourlyReadingsShouldSumToReadingDifference() {
        List<MeterReading> readings = new ArrayList<>();
        for (int i = 0; i <= 16; i++) {
            readings.add(new MeterReading(T0 + i * 15 * 60_000L, 100 + i * 2));
        }

        MeterCalculation.Result result = MeterCalculation.calculate(spec(), readings, T0, T0 + 4 * HOUR);

        double sum = result.hours().stream().mapToDouble(HourlyUsage::usage).sum();
        assertThat(result.hours()).hasSize(4);
        assertThat(sum).isCloseTo(32.0, within(1e-9));
        assertThat(result.startReading()).isEqualTo(100.0);
        assertThat(result.endReading()).isEqualTo(132.0);
        assertThat(result.hours()).allMatch(hour -> hour.quality() == EnergyQuality.COMPLETE);
    }

    /** 用例 2：读数恰好落在整点，直接使用、不插值。 */
    @Test
    void case2_readingsOnHourBoundaryShouldBeUsedDirectly() {
        List<MeterReading> readings = hourlyReadings(100, 5, 3);

        MeterCalculation.Result result = MeterCalculation.calculate(spec(), readings, T0, T0 + 3 * HOUR);

        assertThat(result.hours()).extracting(HourlyUsage::usage).containsExactly(5.0, 5.0, 5.0);
    }

    /** 用例 3：回零（满量程 99999.9）应被识别并补偿。 */
    @Test
    void case3_rolloverShouldBeCompensated() {
        List<MeterReading> readings = List.of(
                new MeterReading(T0, 99_990.0),
                new MeterReading(T0 + HOUR, 5.0),
                new MeterReading(T0 + 2 * HOUR, 20.0));

        MeterCalculation.Result result = MeterCalculation.calculate(
                spec(99_999.9, null, List.of(), List.of()), readings, T0, T0 + 2 * HOUR);

        assertThat(result.hours().get(0).usage()).isCloseTo(14.9, within(1e-9));
        assertThat(result.hours().get(1).usage()).isCloseTo(15.0, within(1e-9));
        assertThat(result.anomalies()).isEmpty();
    }

    /** 用例 4：换表分段计算，溯源中带换表记录 ID。 */
    @Test
    void case4_replacementShouldBeSplitAndTraced() {
        MeterReplacement replacement = new MeterReplacement(77L, T0 + HOUR / 2, 1_100.0, 10.0);
        List<MeterReading> readings = List.of(
                new MeterReading(T0, 1_000.0),
                new MeterReading(T0 + HOUR, 1_200.0));

        MeterCalculation.Result result = MeterCalculation.calculate(
                spec(null, null, List.of(), List.of(replacement)), readings, T0, T0 + HOUR);

        // (1100 − 1000) + (1200 − 10) = 1290
        assertThat(result.hours().get(0).usage()).isCloseTo(1_290.0, within(1e-9));
        assertThat(result.replacementIds()).containsExactly(77L);
    }

    /** 用例 5：读数小幅倒退（抖动）记为 0。 */
    @Test
    void case5_smallBackwardsReadingShouldBeTreatedAsJitter() {
        List<MeterReading> readings = List.of(
                new MeterReading(T0, 1_000.0),
                new MeterReading(T0 + HOUR, 999.995));

        MeterCalculation.Result result = MeterCalculation.calculate(spec(), readings, T0, T0 + HOUR);

        assertThat(result.hours().get(0).usage()).isEqualTo(0.0);
        assertThat(result.hours().get(0).quality()).isEqualTo(EnergyQuality.COMPLETE);
        assertThat(result.anomalies()).isEmpty();
    }

    /** 用例 6：读数大幅倒退记为缺失并告警。 */
    @Test
    void case6_largeBackwardsReadingShouldBeMissingAndWarned() {
        List<MeterReading> readings = List.of(
                new MeterReading(T0, 1_000.0),
                new MeterReading(T0 + HOUR, 900.0));

        MeterCalculation.Result result = MeterCalculation.calculate(spec(), readings, T0, T0 + HOUR);

        assertThat(result.hours().get(0).missing()).isTrue();
        assertThat(result.anomalies())
                .extracting(DataAnomaly::kind)
                .containsExactly(DataAnomaly.READ_BACKWARDS);
    }

    /** 用例 7：读数跳变记为缺失并告警。 */
    @Test
    void case7_jumpShouldBeMissingAndWarned() {
        List<MeterReading> readings = List.of(
                new MeterReading(T0, 1_000.0),
                new MeterReading(T0 + HOUR, 1_500.0));

        MeterCalculation.Result result = MeterCalculation.calculate(
                spec(null, 100.0, List.of(), List.of()), readings, T0, T0 + HOUR);

        assertThat(result.hours().get(0).missing()).isTrue();
        assertThat(result.anomalies()).extracting(DataAnomaly::kind).containsExactly(DataAnomaly.JUMP);
    }

    /** 用例 8：小时中间倍率变化，分段相乘。 */
    @Test
    void case8_ratioChangeInsideHourShouldMultiplySegments() {
        List<MeterRatio> ratios = List.of(
                new MeterRatio(1L, 1.0, T0, T0 + HOUR / 2),
                new MeterRatio(2L, 2.0, T0 + HOUR / 2, null));
        List<MeterReading> readings = List.of(
                new MeterReading(T0, 100.0),
                new MeterReading(T0 + HOUR / 2, 105.0),
                new MeterReading(T0 + HOUR, 110.0));

        MeterCalculation.Result result = MeterCalculation.calculate(
                spec(null, null, ratios, List.of()), readings, T0, T0 + HOUR);

        // 5 × 1 + 5 × 2 = 15
        assertThat(result.hours().get(0).usage()).isCloseTo(15.0, within(1e-9));
        assertThat(result.ratioVersionIds()).containsExactly(1L, 2L);
    }

    /** 用例 9：断线 3 小时后恢复，按历史曲线补齐，总量守恒并标记 ESTIMATED。 */
    @Test
    void case9_gapShouldBeFilledByProfileAndKeepEnergyBalance() {
        List<MeterReading> readings = List.of(
                new MeterReading(T0, 1_000.0),
                new MeterReading(T0 + HOUR, 1_010.0),
                new MeterReading(T0 + 4 * HOUR, 1_100.0),
                new MeterReading(T0 + 5 * HOUR, 1_110.0));

        MeterCalculation.Result calculated = MeterCalculation.calculate(spec(), readings, T0, T0 + 5 * HOUR);
        UsageFiller.FillResult filled = UsageFiller.fill(calculated.hours(), calculated.boundaries(),
                List.of(), hourStarts -> new double[] {1, 2, 3}, 168);

        assertThat(filled.hours()).extracting(HourlyUsage::usage)
                .containsExactly(10.0, 15.0, 30.0, 45.0, 10.0);
        assertThat(filled.hours().subList(1, 4)).allMatch(hour -> hour.quality() == EnergyQuality.ESTIMATED);
        assertThat(filled.windows()).containsExactly(
                new UsageFiller.FillWindow(T0 + HOUR, T0 + 4 * HOUR, UsageFiller.METHOD_PROFILE));
        double total = filled.hours().stream().mapToDouble(HourlyUsage::usage).sum();
        assertThat(total).isCloseTo(110.0, within(1e-9));
    }

    /** 用例 9 补充：历史数据不足时平均分配，超过 7 天不自动补齐。 */
    @Test
    void case9_whenProfileInsufficientShouldSplitEvenlyAndLongGapStayMissing() {
        List<MeterReading> readings = List.of(
                new MeterReading(T0, 0.0),
                new MeterReading(T0 + HOUR, 10.0),
                new MeterReading(T0 + 4 * HOUR, 100.0),
                new MeterReading(T0 + 5 * HOUR, 110.0));

        MeterCalculation.Result calculated = MeterCalculation.calculate(spec(), readings, T0, T0 + 5 * HOUR);
        UsageFiller.FillResult filled = UsageFiller.fill(calculated.hours(), calculated.boundaries(),
                List.of(), hourStarts -> null, 168);
        assertThat(filled.windows()).extracting(UsageFiller.FillWindow::method)
                .containsExactly(UsageFiller.METHOD_EVEN);
        assertThat(filled.hours().get(1).usage()).isCloseTo(30.0, within(1e-9));

        UsageFiller.FillResult tooLong = UsageFiller.fill(calculated.hours(), calculated.boundaries(),
                List.of(), hourStarts -> null, 1);
        assertThat(tooLong.hours().get(1).missing()).isTrue();
        assertThat(tooLong.anomalies()).extracting(DataAnomaly::kind)
                .contains(DataAnomaly.GAP_TOO_LONG);
    }

    /** 用例 10（结算部分）：有缺失小时时结算为 INCOMPLETE，有效比例正确。 */
    @Test
    void case10_settlementWithMissingHoursShouldBeIncomplete() {
        LocalDate date = LocalDate.of(2025, 1, 1);
        List<HourlyUsage> hours = new ArrayList<>();
        long start = DailySettlementCalculator.dayBounds(date, SHANGHAI).start().toEpochMilli();
        for (int index = 0; index < 24; index++) {
            long hour = start + index * HOUR;
            hours.add(index >= 21 ? HourlyUsage.missingHour(hour) : HourlyUsage.measured(hour, 10.0));
        }

        DailySettlement settlement = DailySettlementCalculator.settle(1L, date, SHANGHAI, hours,
                null, null, List.of(), List.of(), List.of(), List.of());

        assertThat(settlement.usage()).isCloseTo(210.0, within(1e-9));
        assertThat(settlement.quality()).isEqualTo(EnergyQuality.INCOMPLETE);
        assertThat(settlement.validRatio()).isEqualByComparingTo(new BigDecimal("0.8750"));
    }

    /** 用例 11：日边界按 Asia/Shanghai，覆盖北京时间 00:00~24:00。 */
    @Test
    void case11_dayBoundaryShouldFollowProjectTimezone() {
        DailySettlementCalculator.DayBounds bounds = DailySettlementCalculator.dayBounds(
                LocalDate.of(2025, 1, 1), SHANGHAI);

        assertThat(bounds.start()).isEqualTo(Instant.parse("2024-12-31T16:00:00Z"));
        assertThat(bounds.end()).isEqualTo(Instant.parse("2025-01-01T16:00:00Z"));

        List<HourlyUsage> hours = new ArrayList<>();
        for (int index = 0; index < 24; index++) {
            hours.add(HourlyUsage.measured(bounds.start().toEpochMilli() + index * HOUR, 1.0));
        }
        DailySettlement settlement = DailySettlementCalculator.settle(1L, LocalDate.of(2025, 1, 1),
                SHANGHAI, hours, 0.0, 24.0, List.of(11L), List.of(), List.of(), List.of());
        assertThat(settlement.usage()).isCloseTo(24.0, within(1e-9));
        assertThat(settlement.quality()).isEqualTo(EnergyQuality.COMPLETE);
        assertThat(settlement.trace()).containsEntry("startReading", 0.0);
    }

    /** 用例 12：虚拟表引用缺失的表时该小时缺失，质量取最差。 */
    @Test
    void case12_virtualMeterShouldPropagateMissingAndWorstQuality() {
        long hour0 = T0;
        long hour1 = T0 + HOUR;
        Map<String, List<HourlyUsage>> base = Map.of(
                "M101", List.of(new HourlyUsage(hour0, 5.0, EnergyQuality.COMPLETE),
                        HourlyUsage.missingHour(hour1)),
                "M102", List.of(new HourlyUsage(hour0, 5.0, EnergyQuality.ESTIMATED),
                        new HourlyUsage(hour1, 5.0, EnergyQuality.COMPLETE)));

        VirtualMeterCalculator.Result result = VirtualMeterCalculator.calculate(
                List.of(new VirtualMeterCalculator.VirtualMeter(9L, "V1", "${M101} - ${M102}")), base);

        List<HourlyUsage> hours = result.hoursByMeterId().get(9L);
        assertThat(hours.get(0).usage()).isEqualTo(0.0);
        assertThat(hours.get(0).quality()).isEqualTo(EnergyQuality.ESTIMATED);
        assertThat(hours.get(1).missing()).isTrue();
    }

    /** 虚拟表结果为负数时保留结果并给出提示。 */
    @Test
    void virtualMeterShouldKeepNegativeResultAndWarn() {
        Map<String, List<HourlyUsage>> base = Map.of(
                "M101", List.of(HourlyUsage.measured(T0, 5.0)),
                "M102", List.of(HourlyUsage.measured(T0, 10.0)));

        VirtualMeterCalculator.Result result = VirtualMeterCalculator.calculate(
                List.of(new VirtualMeterCalculator.VirtualMeter(9L, "V1", "${M101} - ${M102}")), base);

        assertThat(result.hoursByMeterId().get(9L).get(0).usage()).isEqualTo(-5.0);
        assertThat(result.anomalies()).extracting(DataAnomaly::kind)
                .containsExactly(DataAnomaly.VIRTUAL_NEGATIVE);
    }

    /** 用例 14：总表与分表同时存在时，只有叶子表与配置了分摊规则的表参与汇总。 */
    @Test
    void case14_summaryShouldSkipParentMeters() {
        Map<Long, Long> parentById = Map.of(2L, 1L, 3L, 1L);
        Set<Long> meters = Set.of(1L, 2L, 3L, 4L);

        Set<Long> summary = MeterTopology.summaryMeterIds(meters,
                id -> id == 2L || id == 3L ? 1L : null, Set.of());
        assertThat(summary).containsExactlyInAnyOrder(2L, 3L, 4L);

        Set<Long> withAllocation = MeterTopology.summaryMeterIds(meters,
                id -> id == 2L || id == 3L ? 1L : null, Set.of(1L));
        assertThat(withAllocation).containsExactlyInAnyOrder(1L, 2L, 3L, 4L);
        assertThat(MeterTopology.isSummaryMeter(true, false)).isFalse();
        assertThat(MeterTopology.isSummaryMeter(true, true)).isTrue();
        assertThat(MeterTopology.childrenByParent(parentById).get(1L)).containsExactlyInAnyOrder(2L, 3L);
    }

    /** 公式解析、求值与循环引用检查。 */
    @Test
    void formulaShouldParseEvaluateAndRejectCycle() {
        assertThat(VirtualMeterFormula.referencedCodes("${M101} - ${M102} + 1.5"))
                .containsExactly("M101", "M102");
        assertThat(VirtualMeterFormula.evaluate("${M101} \u2212 ${M102}",
                Map.of("M101", 10.0, "M102", 4.0))).isEqualTo(6.0);
        assertThat(VirtualMeterFormula.evaluate("${M101} - ${M102}", Map.of("M101", 10.0))).isNull();

        assertThatThrownBy(() -> VirtualMeterFormula.requireNoCycle("A", "${B}", Map.of("B", "${A}")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("循环");
        assertThatThrownBy(() -> VirtualMeterFormula.parse("${M101} * 2"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
