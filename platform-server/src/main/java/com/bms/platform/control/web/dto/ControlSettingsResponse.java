package com.bms.platform.control.web.dto;

/**
 * 项目控制设置响应（contracts/openapi/control.yaml 的 ControlSettings）。
 */
public record ControlSettingsResponse(
        boolean enabled,
        int maxCommandsPerUserPerMinute,
        int maxCommandsPerProjectPerSecond,
        int defaultBacnetPriorityUi,
        int defaultBacnetPrioritySchedule,
        int defaultBacnetPriorityRule) {
}
