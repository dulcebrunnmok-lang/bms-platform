package com.bms.platform.realtime.web.ws;

import com.bms.platform.realtime.app.ws.RealtimePrincipal;
import com.bms.platform.realtime.app.ws.RealtimeSubscriptionService;
import com.bms.platform.realtime.web.RealtimeIds;
import com.bms.platform.realtime.web.dto.RtSubscribeRequest;
import com.bms.platform.realtime.web.dto.RtUnsubscribeRequest;
import com.bms.platform.shared.tenant.TenantContext;
import jakarta.validation.Valid;
import java.security.Principal;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Controller;

/**
 * 实时订阅（api-design.md 5.2）：
 * <ul>
 *   <li>{@code SEND /app/rt.subscribe {"viewId":"...","pointIds":["..."]}}；</li>
 *   <li>{@code SEND /app/rt.unsubscribe {"viewId":"..."}}。</li>
 * </ul>
 * 推送与回执都发到当前用户的 {@code /user/queue/rt}。
 */
@Controller
public class RealtimeSubscriptionController {

    private final RealtimeSubscriptionService subscriptionService;

    public RealtimeSubscriptionController(RealtimeSubscriptionService subscriptionService) {
        this.subscriptionService = subscriptionService;
    }

    @MessageMapping("rt.subscribe")
    public void subscribe(@Valid @Payload RtSubscribeRequest request, Principal principal) {
        RealtimePrincipal user = requirePrincipal(principal);
        if (user == null) {
            return;
        }
        // WebSocket 消息线程没有 HTTP 请求头，必须显式注入项目上下文，
        // 否则 MyBatis 多租户插件会因缺少 X-Project-Id 拒绝查询（订阅永远失败）。
        try (TenantContext.Scope ignored = TenantContext.useProject(user.projectId())) {
            subscriptionService.subscribe(user, request.viewId(),
                    RealtimeIds.parse(request.pointIds(), "pointIds"));
        }
    }

    @MessageMapping("rt.unsubscribe")
    public void unsubscribe(@Valid @Payload RtUnsubscribeRequest request, Principal principal) {
        RealtimePrincipal user = requirePrincipal(principal);
        if (user == null) {
            return;
        }
        try (TenantContext.Scope ignored = TenantContext.useProject(user.projectId())) {
            subscriptionService.unsubscribe(user, request.viewId());
        }
    }

    /** 未经鉴权的帧已在 ChannelInterceptor 中拒绝，这里只做类型保护。 */
    private static RealtimePrincipal requirePrincipal(Principal principal) {
        return principal instanceof RealtimePrincipal user ? user : null;
    }
}
