package com.bms.platform.alarm.app;

import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 钉钉通知适配器：通知策略 targets 中的机器人 Webhook 地址逐个发送 Markdown。
 *
 * <p>未配置机器人地址时（targets 里只有手机号或为空）跳过，不阻塞其它渠道。
 */
@Component
public class DingtalkNotificationChannel implements NotificationChannel {

    private static final Logger log = LoggerFactory.getLogger(DingtalkNotificationChannel.class);

    public static final String KIND = "DINGTALK";

    private final WebhookSender sender;

    public DingtalkNotificationChannel(WebhookSender sender) {
        this.sender = sender;
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public void send(NotificationMessage message) {
        List<String> urls = message.targets().stream().filter(WebhookSender::isWebhookUrl).toList();
        if (urls.isEmpty()) {
            log.warn("钉钉渠道未配置机器人地址，跳过告警通知 alarmId={} targets={} escalated={}",
                    message.event().id(), message.targets(), message.escalated());
            return;
        }
        Map<String, Object> payload = Map.of("msgtype", "markdown", "markdown",
                Map.of("title", NotificationTexts.title(message),
                        "text", NotificationTexts.markdown(message)));
        for (String url : urls) {
            sender.post(url, payload);
        }
    }
}
