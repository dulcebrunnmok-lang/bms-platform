package com.bms.platform.alarm.app;

import com.bms.platform.alarm.app.view.AlarmEventView;

/**
 * 站内告警推送（STOMP {@code /user/queue/alarms}，api-design.md 5.3）。
 */
public interface AlarmPushPort {

    void push(long userId, AlarmEventView event);
}
