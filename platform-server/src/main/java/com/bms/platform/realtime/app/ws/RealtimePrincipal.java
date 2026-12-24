package com.bms.platform.realtime.app.ws;

import java.security.Principal;
import java.time.Instant;
import java.util.List;

/**
 * WebSocket 会话主体（api-design.md 5.1：CONNECT 帧携带 Authorization 与 X-Project-Id）。
 *
 * <p>STOMP 的后续帧没有登录用户的安全上下文，因此把用户、项目与 Token 过期时间挂在 Principal 上；
 * {@link #getName()} 返回用户 ID，供 {@code /user/queue/*} 的用户目的地使用。
 *
 * @param userId      用户 ID
 * @param projectId   项目 ID（来自 CONNECT 帧的 X-Project-Id）
 * @param sessionId   STOMP 会话 ID
 * @param expiresAt   Access Token 过期时间
 * @param permissions 权限码
 */
public record RealtimePrincipal(long userId, long projectId, String sessionId, Instant expiresAt,
        List<String> permissions) implements Principal {

    @Override
    public String getName() {
        return Long.toString(userId);
    }

    /** Token 是否已过期（过期后客户端应刷新 Token 并重连，api-design.md 5.1）。 */
    public boolean expired(Instant now) {
        return expiresAt != null && !expiresAt.isAfter(now);
    }
}
