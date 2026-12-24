package com.bms.platform.realtime.infra.ws;

import com.bms.platform.realtime.app.ws.RealtimePushBuffer;
import com.bms.platform.realtime.app.ws.RealtimeSubscriptionRegistry;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

/**
 * 连接断开时清理订阅与未推送的缓冲（api-design.md 5.4：重连后由客户端重新发送订阅）。
 */
@Component
public class RealtimeSessionListener {

    private final RealtimeSubscriptionRegistry registry;

    private final RealtimePushBuffer pushBuffer;

    public RealtimeSessionListener(RealtimeSubscriptionRegistry registry, RealtimePushBuffer pushBuffer) {
        this.registry = registry;
        this.pushBuffer = pushBuffer;
    }

    @EventListener
    public void onDisconnect(SessionDisconnectEvent event) {
        String sessionId = StompHeaderAccessor.wrap(event.getMessage()).getSessionId();
        if (sessionId == null) {
            return;
        }
        registry.removeConnection(sessionId);
        pushBuffer.removeSession(sessionId);
    }
}
