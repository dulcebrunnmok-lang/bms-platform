package com.bms.platform.strategy.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * 日程执行计划（M09）：周计划 + 例外日 + 节假日日历共同决定某一天的动作。
 */
public record SchedulePlan(Long id, boolean enabled, Long calendarId, List<Slot> slots,
        List<ExceptionDay> exceptions) {

    public record Action(long pointId, Object value) {
    }

    public record Slot(List<Integer> daysOfWeek, LocalTime time, List<Action> actions) {
    }

    public record ExceptionDay(LocalDate date, boolean skip, List<Action> actions) {
    }

    public record Occurrence(Long scheduleId, Instant at, List<Action> actions, boolean skipped) {
    }
}
