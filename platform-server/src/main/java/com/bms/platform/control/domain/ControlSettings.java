package com.bms.platform.control.domain;

/**
 * 项目控制设置（contracts/openapi/control.yaml 的 ControlSettings）。
 *
 * <p>未配置时使用以下默认值：总开关开启、每用户每分钟 30 条、每项目每秒 20 条。
 */
public record ControlSettings(
        boolean enabled,
        int maxCommandsPerUserPerMinute,
        int maxCommandsPerProjectPerSecond,
        int defaultBacnetPriorityUi,
        int defaultBacnetPrioritySchedule,
        int defaultBacnetPriorityRule) {

    public static ControlSettings defaults() {
        return new ControlSettings(true, 30, 20, 8, 12, 14);
    }

    /** 按来源选择默认 BACnet 优先级（control-safety.md 6.1）。 */
    public int defaultPriority(CommandSource source) {
        return switch (source) {
            case SCHEDULE, SCENE -> defaultBacnetPrioritySchedule;
            case RULE -> defaultBacnetPriorityRule;
            default -> defaultBacnetPriorityUi;
        };
    }
}
