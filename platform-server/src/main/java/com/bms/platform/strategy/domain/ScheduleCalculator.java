package com.bms.platform.strategy.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * 日程预览与调度共用的纯计算逻辑（M09）。
 *
 * <p>优先级：例外日 &gt; 节假日 &gt; 周计划。例外日按日期整体覆盖当天的所有时段：
 * {@code skip=true} 表示跳过，{@code actions} 非空表示在当天 00:00 执行这些动作。
 */
public final class ScheduleCalculator {

    private ScheduleCalculator() {
    }

    /** 某一天的执行计划（按时间排序）。 */
    public static List<SchedulePlan.Occurrence> occurrencesForDate(SchedulePlan plan, LocalDate date,
            ZoneId zone, Set<LocalDate> holidays) {
        if (!plan.enabled()) {
            return List.of();
        }
        List<SchedulePlan.Occurrence> occurrences = new ArrayList<>();
        SchedulePlan.ExceptionDay exception = plan.exceptions().stream()
                .filter(item -> item.date().equals(date))
                .findFirst().orElse(null);
        if (exception != null) {
            if (exception.skip()) {
                occurrences.add(new SchedulePlan.Occurrence(plan.id(), at(date, java.time.LocalTime.MIDNIGHT, zone),
                        List.of(), true));
            } else if (!exception.actions().isEmpty()) {
                occurrences.add(new SchedulePlan.Occurrence(plan.id(), at(date, java.time.LocalTime.MIDNIGHT, zone),
                        exception.actions(), false));
            }
            return occurrences;
        }
        boolean holiday = holidays.contains(date);
        for (SchedulePlan.Slot slot : plan.slots()) {
            if (!slot.daysOfWeek().contains(date.getDayOfWeek().getValue())) {
                continue;
            }
            occurrences.add(new SchedulePlan.Occurrence(plan.id(), at(date, slot.time(), zone),
                    slot.actions(), holiday));
        }
        occurrences.sort(Comparator.comparing(SchedulePlan.Occurrence::at));
        return occurrences;
    }

    /** 未来 {@code days} 天（含 from）的执行计划。 */
    public static List<SchedulePlan.Occurrence> occurrences(SchedulePlan plan, LocalDate from, int days,
            ZoneId zone, Set<LocalDate> holidays) {
        List<SchedulePlan.Occurrence> result = new ArrayList<>();
        for (int index = 0; index < days; index += 1) {
            result.addAll(occurrencesForDate(plan, from.plusDays(index), zone, holidays));
        }
        result.sort(Comparator.comparing(SchedulePlan.Occurrence::at));
        return result;
    }

    private static Instant at(LocalDate date, java.time.LocalTime time, ZoneId zone) {
        return ZonedDateTime.of(date, time, zone).toInstant();
    }
}
