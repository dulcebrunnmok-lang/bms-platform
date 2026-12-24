package com.bms.platform.alarm.api;

/**
 * 告警模块权限码（api-design.md 第 2 节），字典见 V202612242200__alarm_init.sql。
 */
public final class AlarmPermissionCodes {

    public static final String RULE_READ = "alm:rule:read";

    public static final String RULE_WRITE = "alm:rule:write";

    public static final String ALARM_READ = "alm:alarm:read";

    public static final String ALARM_HANDLE = "alm:alarm:handle";

    public static final String SHELF_READ = "alm:shelf:read";

    public static final String SHELF_WRITE = "alm:shelf:write";

    public static final String NOTIFY_READ = "alm:notify:read";

    public static final String NOTIFY_WRITE = "alm:notify:write";

    private AlarmPermissionCodes() {
    }
}
