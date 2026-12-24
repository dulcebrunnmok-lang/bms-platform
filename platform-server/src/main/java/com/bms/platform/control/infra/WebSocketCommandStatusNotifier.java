package com.bms.platform.control.infra;

import com.bms.platform.control.app.CommandStatusNotifier;
import com.bms.platform.control.app.view.CommandView;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

/**
 * 通过 STOMP 推送指令状态变化：{@code /user/queue/cmd}（api-design.md 5.3）。
 *
 * <p>没有 STOMP 配置（例如单元测试、仅 API 部署）时自动降级为空实现。
 */
@Service
public class WebSocketCommandStatusNotifier implements CommandStatusNotifier {

    private static final Logger log = LoggerFactory.getLogger(WebSocketCommandStatusNotifier.class);

    private final ObjectProvider<SimpMessagingTemplate> messagingTemplate;

    public WebSocketCommandStatusNotifier(ObjectProvider<SimpMessagingTemplate> messagingTemplate) {
        this.messagingTemplate = messagingTemplate;
    }

    @Override
    public void notify(long userId, CommandView command) {
        SimpMessagingTemplate template = messagingTemplate.getIfAvailable();
        if (template == null) {
            return;
        }
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("t", "cmd.status");
        message.put("command", command);
        try {
            template.convertAndSendToUser(Long.toString(userId), "/queue/cmd", message);
        } catch (RuntimeException ex) {
            log.warn("推送控制指令状态失败 cmdId={}：{}", command.id(), ex.getMessage());
        }
    }
}
