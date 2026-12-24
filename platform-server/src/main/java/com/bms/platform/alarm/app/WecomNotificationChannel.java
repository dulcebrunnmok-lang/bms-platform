package com.bms.platform.alarm.app;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 企业微信通知适配器（未配置应用凭据时跳过）。
 */
@Component
public class WecomNotificationChannel implements NotificationChannel {

    private static final Logger log = LoggerFactory.getLogger(WecomNotificationChannel.class);

    public static final String KIND = "WECOM";

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public void send(NotificationMessage message) {
        log.warn("企业微信渠道未配置，跳过告警通知 alarmId={} targets={} escalated={}",
                message.event().id(), message.targets(), message.escalated());
    }
}
