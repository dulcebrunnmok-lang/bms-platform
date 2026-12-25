package com.bms.platform.strategy.web.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * 策略联动接口 DTO（contracts/openapi/strategy.yaml）。
 */
public final class StrategyDtos {

    private StrategyDtos() {
    }

    public record ActionInput(@NotNull Long pointId, Object value) {
    }

    public record SlotInput(@NotEmpty List<@NotNull @Min(1) @Max(7) Integer> daysOfWeek,
            @NotBlank @Pattern(regexp = "^([01][0-9]|2[0-3]):[0-5][0-9]$",
                    message = "time 必须为 HH:mm") String time,
            List<@Valid ActionInput> actions) {
    }

    public record ExceptionInput(@NotNull LocalDate date, Boolean skip,
            List<@Valid ActionInput> actions) {
    }

    public record HolidayInput(@NotNull LocalDate date, String name) {
    }

    public record CalendarRequest(@NotBlank String name, @NotNull List<@Valid HolidayInput> holidays,
            Integer version) {
    }

    public record CalendarResponse(Long id, String name, List<HolidayInput> holidays, Long createdBy,
            Integer version) {
    }

    public record ScheduleRequest(@NotBlank String name, Long calendarId, Boolean enabled,
            @NotNull List<@Valid SlotInput> slots, List<@Valid ExceptionInput> exceptions,
            Integer version) {
    }

    public record ScheduleResponse(Long id, String name, Long calendarId, boolean enabled,
            List<SlotInput> slots, List<ExceptionInput> exceptions, Long createdBy, Integer version) {
    }

    public record OccurrenceResponse(Long scheduleId, Instant at, List<ActionInput> actions,
            boolean skipped) {
    }

    public record SceneRequest(@NotBlank String name, Integer intervalS, String failureStrategy,
            @NotEmpty List<@Valid ActionInput> actions, Integer version) {
    }

    public record SceneResponse(Long id, String name, int intervalS, String failureStrategy,
            List<ActionInput> actions, Long createdBy, Integer version) {
    }

    public record ExecuteResponse(Long executionId) {
    }

    public record ExecutionResponse(Long id, String triggerType, Long sceneId, Long scheduleId,
            String status, int totalActions, int succeeded, int failed, String message,
            Instant startedAt, Instant finishedAt, Long createdBy) {
    }
}
