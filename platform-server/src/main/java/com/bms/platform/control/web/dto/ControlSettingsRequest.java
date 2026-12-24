package com.bms.platform.control.web.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 项目控制设置请求（contracts/openapi/control.yaml 的 ControlSettings）。
 *
 * <p>除 {@code enabled} 外的字段为空时使用默认值（见 {@code ControlSettings.defaults()}）。
 */
public record ControlSettingsRequest(
        @NotNull Boolean enabled,
        Integer maxCommandsPerUserPerMinute,
        Integer maxCommandsPerProjectPerSecond,
        Integer defaultBacnetPriorityUi,
        Integer defaultBacnetPrioritySchedule,
        Integer defaultBacnetPriorityRule) {
}
