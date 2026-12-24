package com.bms.platform.alarm.app;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 钉钉通知适配器（未配置机器人凭据时跳过）。
 */
@Component
public class DingtalkNotificationChannel implements NotificationChannel {

    private static final Logger log = LoggerFactory.getLogger(DingtalkNotificationChannel.class);

    public static final String KIND = "DINGTALK";

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public void send(NotificationMessage message) {
        log.warn("钉钉渠道未配置，跳过告警通知 alarmId={} targets={} escalated={}", message.event().id(),
                message.targets(), message.escalated());
    }
}
