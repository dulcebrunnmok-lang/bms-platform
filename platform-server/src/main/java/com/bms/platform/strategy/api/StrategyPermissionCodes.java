package com.bms.platform.strategy.api;

/**
 * 策略联动权限码（api-design.md 第 2 节，M09）。
 */
public final class StrategyPermissionCodes {

    public static final String SCHEDULE_READ = "strategy:schedule:read";

    public static final String SCHEDULE_WRITE = "strategy:schedule:write";

    public static final String CALENDAR_READ = "strategy:calendar:read";

    public static final String CALENDAR_WRITE = "strategy:calendar:write";

    public static final String SCENE_READ = "strategy:scene:read";

    public static final String SCENE_WRITE = "strategy:scene:write";

    public static final String SCENE_EXECUTE = "strategy:scene:execute";

    private StrategyPermissionCodes() {
    }
}
