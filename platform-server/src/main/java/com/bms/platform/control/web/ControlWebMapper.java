package com.bms.platform.control.web;

import com.bms.platform.control.app.CommandIntent;
import com.bms.platform.control.app.view.CommandView;
import com.bms.platform.control.app.view.PrepareView;
import com.bms.platform.control.domain.CommandAction;
import com.bms.platform.control.domain.CommandSource;
import com.bms.platform.control.domain.ControlSettings;
import com.bms.platform.control.domain.ValidationCheck;
import com.bms.platform.control.web.dto.CommandIntentRequest;
import com.bms.platform.control.web.dto.CommandRequest;
import com.bms.platform.control.web.dto.ControlCommandResponse;
import com.bms.platform.control.web.dto.ControlSettingsRequest;
import com.bms.platform.control.web.dto.ControlSettingsResponse;
import com.bms.platform.control.web.dto.PrepareResponse;
import com.bms.platform.control.web.dto.ValidationCheckResponse;

/**
 * 视图/请求 → DTO 的转换（ID 一律转换为字符串，api-design.md 1）。
 */
final class ControlWebMapper {

    private ControlWebMapper() {
    }

    static CommandIntent toIntent(CommandIntentRequest request) {
        return new CommandIntent(ControlIds.require(request.pointId(), "pointId"), request.value(),
                CommandAction.parse(request.action()), CommandSource.parse(request.source()), null, null);
    }

    static CommandIntent toIntent(CommandRequest request) {
        return new CommandIntent(ControlIds.require(request.pointId(), "pointId"), request.value(),
                CommandAction.parse(request.action()), CommandSource.parse(request.source()),
                request.confirmToken(), request.reason());
    }

    static PrepareResponse toResponse(PrepareView view) {
        return new PrepareResponse(
                view.allowed(),
                Long.toString(view.pointId()),
                view.currentValue(),
                view.currentQuality(),
                view.targetValue(),
                view.unit(),
                view.level(),
                view.requiresConfirm(),
                view.requiresReason(),
                view.confirmToken(),
                view.confirmExpiresAt(),
                view.checks().stream().map(ControlWebMapper::toResponse).toList());
    }

    static ValidationCheckResponse toResponse(ValidationCheck check) {
        return new ValidationCheckResponse(check.step(), check.name(), check.passed(), check.code(),
                check.message());
    }

    static ControlCommandResponse toResponse(CommandView view) {
        return new ControlCommandResponse(
                Long.toString(view.id()),
                Long.toString(view.pointId()),
                view.equipId() == null ? null : Long.toString(view.equipId()),
                view.targetValue(),
                view.source(),
                Long.toString(view.requestedBy()),
                view.status(),
                view.rejectReason(),
                view.sentAt(),
                view.ackedAt(),
                view.readbackValue(),
                view.expireAt(),
                view.traceId(),
                view.reason());
    }

    static ControlSettings toSettings(ControlSettingsRequest request) {
        ControlSettings defaults = ControlSettings.defaults();
        return new ControlSettings(
                Boolean.TRUE.equals(request.enabled()),
                orDefault(request.maxCommandsPerUserPerMinute(), defaults.maxCommandsPerUserPerMinute()),
                orDefault(request.maxCommandsPerProjectPerSecond(), defaults.maxCommandsPerProjectPerSecond()),
                orDefault(request.defaultBacnetPriorityUi(), defaults.defaultBacnetPriorityUi()),
                orDefault(request.defaultBacnetPrioritySchedule(), defaults.defaultBacnetPrioritySchedule()),
                orDefault(request.defaultBacnetPriorityRule(), defaults.defaultBacnetPriorityRule()));
    }

    static ControlSettingsResponse toResponse(ControlSettings settings) {
        return new ControlSettingsResponse(settings.enabled(), settings.maxCommandsPerUserPerMinute(),
                settings.maxCommandsPerProjectPerSecond(), settings.defaultBacnetPriorityUi(),
                settings.defaultBacnetPrioritySchedule(), settings.defaultBacnetPriorityRule());
    }

    private static int orDefault(Integer value, int fallback) {
        return value == null ? fallback : value;
    }
}
