package com.bms.platform.strategy.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * 日程计算的纯逻辑测试（M09）。
 */
class ScheduleCalculatorTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private static final LocalDate MONDAY = LocalDate.of(2026, 3, 2);

    @Test
    void occurrences_forDate_shouldMatchWeekdaySlots() {
        SchedulePlan plan = new SchedulePlan(1L, true, null,
                List.of(new SchedulePlan.Slot(List.of(1, 2, 3, 4, 5), LocalTime.of(9, 0),
                        List.of(new SchedulePlan.Action(9001L, 1)))),
                List.of());
        List<SchedulePlan.Occurrence> occurrences = ScheduleCalculator.occurrencesForDate(plan, MONDAY,
                ZONE, Set.of());
        assertThat(occurrences).hasSize(1);
        assertThat(occurrences.get(0).at()).isEqualTo(Instant.parse("2026-03-02T01:00:00Z"));
        assertThat(occurrences.get(0).skipped()).isFalse();
    }

    @Test
    void occurrences_forDate_whenWeekend_shouldBeEmpty() {
        SchedulePlan plan = new SchedulePlan(1L, true, null,
                List.of(new SchedulePlan.Slot(List.of(1, 2, 3, 4, 5), LocalTime.of(9, 0),
                        List.of(new SchedulePlan.Action(9001L, 1)))),
                List.of());
        assertThat(ScheduleCalculator.occurrencesForDate(plan, MONDAY.plusDays(5), ZONE, Set.of()))
                .isEmpty();
    }

    @Test
    void occurrences_forDate_whenHoliday_shouldMarkSkipped() {
        SchedulePlan plan = new SchedulePlan(1L, true, null,
                List.of(new SchedulePlan.Slot(List.of(1, 2, 3, 4, 5, 6, 7), LocalTime.of(9, 0),
                        List.of(new SchedulePlan.Action(9001L, 1)))),
                List.of());
        List<SchedulePlan.Occurrence> occurrences = ScheduleCalculator.occurrencesForDate(plan, MONDAY,
                ZONE, Set.of(MONDAY));
        assertThat(occurrences).hasSize(1);
        assertThat(occurrences.get(0).skipped()).isTrue();
    }

    @Test
    void occurrences_forDate_whenExceptionSkip_shouldOverrideSlots() {
        SchedulePlan plan = new SchedulePlan(1L, true, null,
                List.of(new SchedulePlan.Slot(List.of(1, 2, 3, 4, 5, 6, 7), LocalTime.of(9, 0),
                        List.of(new SchedulePlan.Action(9001L, 1)))),
                List.of(new SchedulePlan.ExceptionDay(MONDAY, true, List.of())));
        List<SchedulePlan.Occurrence> occurrences = ScheduleCalculator.occurrencesForDate(plan, MONDAY,
                ZONE, Set.of());
        assertThat(occurrences).hasSize(1);
        assertThat(occurrences.get(0).skipped()).isTrue();
        assertThat(occurrences.get(0).at()).isEqualTo(Instant.parse("2026-03-01T16:00:00Z"));
    }

    @Test
    void occurrences_forDate_whenExceptionActions_shouldReplaceSlots() {
        SchedulePlan plan = new SchedulePlan(1L, true, null,
                List.of(new SchedulePlan.Slot(List.of(1, 2, 3, 4, 5, 6, 7), LocalTime.of(9, 0),
                        List.of(new SchedulePlan.Action(9001L, 1)))),
                List.of(new SchedulePlan.ExceptionDay(MONDAY, false,
                        List.of(new SchedulePlan.Action(9002L, 0)))));
        List<SchedulePlan.Occurrence> occurrences = ScheduleCalculator.occurrencesForDate(plan, MONDAY,
                ZONE, Set.of());
        assertThat(occurrences).hasSize(1);
        assertThat(occurrences.get(0).skipped()).isFalse();
        assertThat(occurrences.get(0).actions()).extracting(SchedulePlan.Action::pointId)
                .containsExactly(9002L);
    }

    @Test
    void occurrences_whenDisabled_shouldBeEmpty() {
        SchedulePlan plan = new SchedulePlan(1L, false, null, List.of(), List.of());
        assertThat(ScheduleCalculator.occurrences(plan, MONDAY, 7, ZONE, Set.of())).isEmpty();
    }

    @Test
    void occurrences_shouldCoverSevenDaysAndSortByTime() {
        SchedulePlan plan = new SchedulePlan(1L, true, null,
                List.of(new SchedulePlan.Slot(List.of(1, 2, 3, 4, 5, 6, 7), LocalTime.of(9, 0),
                        List.of(new SchedulePlan.Action(9001L, 1)))),
                List.of());
        List<SchedulePlan.Occurrence> occurrences = ScheduleCalculator.occurrences(plan, MONDAY, 7, ZONE,
                Set.of());
        assertThat(occurrences).hasSize(7);
        assertThat(occurrences.get(0).at()).isBefore(occurrences.get(6).at());
    }
}
