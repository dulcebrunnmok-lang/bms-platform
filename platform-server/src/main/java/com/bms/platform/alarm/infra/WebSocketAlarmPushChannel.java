package com.bms.platform.alarm.infra;

import com.bms.platform.alarm.app.AlarmPushPort;
import com.bms.platform.alarm.app.view.AlarmEventView;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

/**
 * 通过 STOMP 推送告警到 {@code /user/queue/alarms}（已按用户数据权限过滤由调用方完成）。
 */
@Service
public class WebSocketAlarmPushChannel implements AlarmPushPort {

    private static final Logger log = LoggerFactory.getLogger(WebSocketAlarmPushChannel.class);

    private final ObjectProvider<SimpMessagingTemplate> messagingTemplate;

    public WebSocketAlarmPushChannel(ObjectProvider<SimpMessagingTemplate> messagingTemplate) {
        this.messagingTemplate = messagingTemplate;
    }

    @Override
    public void push(long userId, AlarmEventView event) {
        SimpMessagingTemplate template = messagingTemplate.getIfAvailable();
        if (template == null) {
            return;
        }
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("t", "alarm");
        message.put("event", event);
        try {
            template.convertAndSendToUser(Long.toString(userId), "/queue/alarms", message);
        } catch (RuntimeException ex) {
            log.warn("推送告警失败 alarmId={}：{}", event.id(), ex.getMessage());
        }
    }
}
