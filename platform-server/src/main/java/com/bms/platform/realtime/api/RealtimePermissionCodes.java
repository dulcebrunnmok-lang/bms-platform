package com.bms.platform.realtime.api;

/**
 * 实时与历史查询权限码（api-design.md 第 2 节：`{模块}:{资源}:{动作}`）。
 *
 * <p>权限码字典存于 {@code iam_permission} 表，见 V202612242000__realtime_query.sql。
 */
public final class RealtimePermissionCodes {

    /** 查看实时值与历史曲线（含导出）。 */
    public static final String VALUE_READ = "rt:value:read";

    private RealtimePermissionCodes() {
    }
}
