package com.bms.platform.realtime.infra.ws;

import com.bms.platform.realtime.app.ws.RealtimePushChannel;
import org.springframework.messaging.simp.SimpMessagingTemplate;

/**
 * STOMP 推送实现：所有实时消息都发到用户的 {@code /user/queue/rt}（api-design.md 5.2）。
 */
public class StompRealtimePushChannel implements RealtimePushChannel {

    private final SimpMessagingTemplate messagingTemplate;

    public StompRealtimePushChannel(SimpMessagingTemplate messagingTemplate) {
        this.messagingTemplate = messagingTemplate;
    }

    @Override
    public void pushToUser(long userId, Object payload) {
        messagingTemplate.convertAndSendToUser(Long.toString(userId), "/queue/rt", payload);
    }
}
