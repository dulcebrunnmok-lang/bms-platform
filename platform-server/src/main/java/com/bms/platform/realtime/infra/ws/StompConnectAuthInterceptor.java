package com.bms.platform.realtime.infra.ws;

import com.bms.platform.iam.api.DataScopeService;
import com.bms.platform.realtime.api.RealtimePermissionCodes;
import com.bms.platform.realtime.app.ws.RealtimePrincipal;
import com.bms.platform.realtime.app.ws.RealtimeSubscriptionRegistry;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

/**
 * STOMP 连接鉴权（api-design.md 5.1）。
 *
 * <p>握手请求 {@code /ws} 在 HTTP 层放行，身份由 CONNECT 帧头部的
 * {@code Authorization: Bearer {token}} 与 {@code X-Project-Id} 确定：
 * <ol>
 *   <li>校验 Access Token 与 {@code rt:value:read} 权限码；</li>
 *   <li>校验用户有该项目的访问权限；</li>
 *   <li>每个用户最多 {@value RealtimeSubscriptionRegistry#MAX_CONNECTIONS_PER_USER} 个连接。</li>
 * </ol>
 */
public class StompConnectAuthInterceptor implements ChannelInterceptor {

    private static final Logger log = LoggerFactory.getLogger(StompConnectAuthInterceptor.class);

    private static final String PROJECT_HEADER = "X-Project-Id";

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtDecoder jwtDecoder;

    private final DataScopeService dataScopeService;

    private final RealtimeSubscriptionRegistry registry;

    public StompConnectAuthInterceptor(JwtDecoder jwtDecoder, DataScopeService dataScopeService,
            RealtimeSubscriptionRegistry registry) {
        this.jwtDecoder = jwtDecoder;
        this.dataScopeService = dataScopeService;
        this.registry = registry;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null) {
            return message;
        }
        StompCommand command = accessor.getCommand();
        if (StompCommand.CONNECT.equals(command)) {
            authenticate(accessor);
        } else if (accessor.getUser() == null && (StompCommand.SEND.equals(command)
                || StompCommand.SUBSCRIBE.equals(command))) {
            throw new MessagingException("未认证：请先发送携带 Authorization 的 CONNECT 帧");
        }
        return message;
    }

    private void authenticate(StompHeaderAccessor accessor) {
        String authorization = nativeHeader(accessor, "Authorization");
        if (authorization == null || !authorization.startsWith(BEARER_PREFIX)) {
            throw new MessagingException("CONNECT 帧缺少 Authorization: Bearer {token}");
        }
        Jwt jwt;
        try {
            jwt = jwtDecoder.decode(authorization.substring(BEARER_PREFIX.length()).trim());
        } catch (JwtException ex) {
            throw new MessagingException("Access Token 无效或已过期");
        }
        long userId;
        try {
            userId = Long.parseLong(jwt.getSubject());
        } catch (NumberFormatException ex) {
            throw new MessagingException("Access Token 的 subject 不是合法用户 ID");
        }
        List<String> permissions = jwt.getClaimAsStringList("perm");
        if (permissions == null || !permissions.contains(RealtimePermissionCodes.VALUE_READ)) {
            throw new MessagingException("没有实时值订阅权限");
        }
        String projectHeader = nativeHeader(accessor, PROJECT_HEADER);
        long projectId;
        try {
            projectId = Long.parseLong(projectHeader == null ? "" : projectHeader.trim());
        } catch (NumberFormatException ex) {
            throw new MessagingException("CONNECT 帧缺少合法的 " + PROJECT_HEADER);
        }
        if (!dataScopeService.canAccessProject(userId, projectId)) {
            throw new MessagingException("没有该项目的访问权限");
        }
        RealtimePrincipal principal = new RealtimePrincipal(userId, projectId, accessor.getSessionId(),
                jwt.getExpiresAt(), List.copyOf(permissions));
        if (!registry.registerConnection(principal)) {
            throw new MessagingException("同一用户最多 "
                    + RealtimeSubscriptionRegistry.MAX_CONNECTIONS_PER_USER + " 个实时连接");
        }
        accessor.setUser(principal);
        log.debug("STOMP 连接已认证 userId={} projectId={} sessionId={}", userId, projectId,
                accessor.getSessionId());
    }

    /** STOMP 原生头大小写不敏感（不同客户端实现不一致）。 */
    private static String nativeHeader(StompHeaderAccessor accessor, String name) {
        Map<String, List<String>> headers = accessor.toNativeHeaderMap();
        if (headers == null) {
            return null;
        }
        for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
            if (entry.getKey() != null
                    && entry.getKey().toLowerCase(Locale.ROOT).equals(name.toLowerCase(Locale.ROOT))) {
                List<String> values = entry.getValue();
                return values == null || values.isEmpty() ? null : values.get(0);
            }
        }
        return null;
    }
}
