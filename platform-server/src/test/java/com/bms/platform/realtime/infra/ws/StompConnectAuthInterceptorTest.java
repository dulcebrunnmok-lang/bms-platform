package com.bms.platform.realtime.infra.ws;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.bms.platform.iam.api.DataScopeService;
import com.bms.platform.realtime.app.ws.RealtimePrincipal;
import com.bms.platform.realtime.app.ws.RealtimeSubscriptionRegistry;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

/**
 * STOMP CONNECT 鉴权（api-design.md 5.1）。
 */
class StompConnectAuthInterceptorTest {

    private static final long USER_ID = 1001L;

    private static final long PROJECT_ID = 1L;

    private JwtDecoder jwtDecoder;

    private DataScopeService dataScopeService;

    private RealtimeSubscriptionRegistry registry;

    private StompConnectAuthInterceptor interceptor;

    @BeforeEach
    void setUp() {
        jwtDecoder = mock(JwtDecoder.class);
        dataScopeService = mock(DataScopeService.class);
        registry = new RealtimeSubscriptionRegistry();
        interceptor = new StompConnectAuthInterceptor(jwtDecoder, dataScopeService, registry);
        when(dataScopeService.canAccessProject(USER_ID, PROJECT_ID)).thenReturn(true);
    }

    @Test
    void connect_shouldAttachPrincipalWhenTokenAndProjectAreValid() {
        when(jwtDecoder.decode("token-1")).thenReturn(jwt(List.of("rt:value:read")));

        Message<?> message = interceptor.preSend(connectMessage("Bearer token-1", "1"), null);

        StompHeaderAccessor accessor = StompHeaderAccessor.wrap(message);
        assertThat(accessor.getUser()).isInstanceOf(RealtimePrincipal.class);
        RealtimePrincipal principal = (RealtimePrincipal) accessor.getUser();
        assertThat(principal.userId()).isEqualTo(USER_ID);
        assertThat(principal.projectId()).isEqualTo(PROJECT_ID);
        assertThat(registry.connectionCount(USER_ID)).isEqualTo(1);
    }

    @Test
    void connect_shouldRejectMissingAuthorization() {
        assertThatThrownBy(() -> interceptor.preSend(connectMessage(null, "1"), null))
                .isInstanceOf(MessagingException.class)
                .hasMessageContaining("Authorization");
    }

    @Test
    void connect_shouldRejectInvalidToken() {
        when(jwtDecoder.decode("bad")).thenThrow(new JwtException("expired"));

        assertThatThrownBy(() -> interceptor.preSend(connectMessage("Bearer bad", "1"), null))
                .isInstanceOf(MessagingException.class)
                .hasMessageContaining("无效");
    }

    @Test
    void connect_shouldRejectWhenPermissionMissing() {
        when(jwtDecoder.decode("token-2")).thenReturn(jwt(List.of("ast:point:read")));

        assertThatThrownBy(() -> interceptor.preSend(connectMessage("Bearer token-2", "1"), null))
                .isInstanceOf(MessagingException.class)
                .hasMessageContaining("权限");
    }

    @Test
    void connect_shouldRejectWhenProjectNotAccessible() {
        when(jwtDecoder.decode("token-3")).thenReturn(jwt(List.of("rt:value:read")));
        when(dataScopeService.canAccessProject(USER_ID, 99L)).thenReturn(false);

        assertThatThrownBy(() -> interceptor.preSend(connectMessage("Bearer token-3", "99"), null))
                .isInstanceOf(MessagingException.class)
                .hasMessageContaining("项目");
    }

    @Test
    void connect_shouldRejectSixthConnectionOfSameUser() {
        when(jwtDecoder.decode("token-4")).thenReturn(jwt(List.of("rt:value:read")));
        for (int index = 0; index < RealtimeSubscriptionRegistry.MAX_CONNECTIONS_PER_USER; index++) {
            interceptor.preSend(connectMessage("Bearer token-4", "1", "s" + index), null);
        }

        assertThatThrownBy(() -> interceptor.preSend(connectMessage("Bearer token-4", "1", "s-x"), null))
                .isInstanceOf(MessagingException.class)
                .hasMessageContaining("最多");
    }

    @Test
    void send_shouldRejectWhenNotAuthenticated() {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.SEND);
        accessor.setSessionId("s1");

        assertThatThrownBy(() -> interceptor.preSend(message(accessor), null))
                .isInstanceOf(MessagingException.class)
                .hasMessageContaining("未认证");
    }

    private static Jwt jwt(List<String> permissions) {
        Instant now = Instant.now();
        return Jwt.withTokenValue("token")
                .header("alg", "HS256")
                .subject(Long.toString(USER_ID))
                .issuedAt(now)
                .expiresAt(now.plusSeconds(600))
                .claim("perm", permissions)
                .build();
    }

    private static Message<?> connectMessage(String authorization, String projectId) {
        return connectMessage(authorization, projectId, "session-1");
    }

    private static Message<?> connectMessage(String authorization, String projectId, String sessionId) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.CONNECT);
        accessor.setSessionId(sessionId);
        if (authorization != null) {
            accessor.addNativeHeader("Authorization", authorization);
        }
        if (projectId != null) {
            accessor.addNativeHeader("X-Project-Id", projectId);
        }
        return message(accessor);
    }

    private static Message<?> message(StompHeaderAccessor accessor) {
        // 保持可修改：拦截器需要在 CONNECT 帧上写入 user
        accessor.setLeaveMutable(true);
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }
}
