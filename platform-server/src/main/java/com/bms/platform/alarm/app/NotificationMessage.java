package com.bms.platform.alarm.app;

import com.bms.platform.alarm.app.view.AlarmEventView;
import java.util.List;

/**
 * 通知消息：一条告警事件按策略发送到各渠道。
 *
 * @param escalated 是否为超时未确认后的升级通知
 * @param targets   渠道目标（手机号、企业微信用户、钉钉用户等）
 */
public record NotificationMessage(AlarmEventView event, String policyName, boolean escalated,
        List<String> targets) {
}
