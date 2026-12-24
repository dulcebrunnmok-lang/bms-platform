package com.bms.platform.alarm.app;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 短信通知适配器。
 *
 * <p>一期只提供适配器与调用编排，短信服务商参数由部署环境注入；未配置时记录告警并跳过，
 * 不影响站内通知与告警生命周期。
 */
@Component
public class SmsNotificationChannel implements NotificationChannel {

    private static final Logger log = LoggerFactory.getLogger(SmsNotificationChannel.class);

    public static final String KIND = "SMS";

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public void send(NotificationMessage message) {
        log.warn("短信渠道未配置，跳过告警通知 alarmId={} targets={} escalated={}", message.event().id(),
                message.targets(), message.escalated());
    }
}
