package com.bms.platform.realtime.infra.ws;

import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

/**
 * STOMP 端点与消息代理（api-design.md 5.1）：原生 WebSocket {@code /ws}，不使用 SockJS。
 *
 * <p>用户目的地 {@code /user/queue/*} 由简单代理承载；客户端声明订阅走 {@code /app/rt.*}。
 */
@Configuration(proxyBeanMethods = false)
@EnableWebSocketMessageBroker
public class RealtimeWebSocketConfiguration implements WebSocketMessageBrokerConfigurer {

    private final StompConnectAuthInterceptor authInterceptor;

    public RealtimeWebSocketConfiguration(StompConnectAuthInterceptor authInterceptor) {
        this.authInterceptor = authInterceptor;
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        // 前端经 Nginx 同域访问，但容器内后端看到的 Host 与浏览器 Origin 不同，
        // 必须显式放行来源，否则握手返回 403；生产可改为具体域名。
        registry.addEndpoint("/ws").setAllowedOriginPatterns("*");
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/queue");
        registry.setApplicationDestinationPrefixes("/app");
        registry.setUserDestinationPrefix("/user");
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(authInterceptor);
    }
}
