package com.bms.platform.realtime.infra.security;

import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.error.CommonErrorCode;
import java.util.OptionalLong;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * 当前登录用户（来自 Spring Security 上下文，principal 为 JWT）。
 *
 * <p>IAM 的用户上下文在 {@code iam.infra}，其他模块不能引用（dev-conventions 2.1-1），
 * 这里只读取 JWT 的 subject。
 */
public final class RealtimeActor {

    private RealtimeActor() {
    }

    /** 当前用户 ID；未认证时为空。 */
    public static OptionalLong id() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken jwtAuthentication
                && authentication.isAuthenticated()) {
            try {
                return OptionalLong.of(Long.parseLong(jwtAuthentication.getToken().getSubject()));
            } catch (NumberFormatException ex) {
                return OptionalLong.empty();
            }
        }
        return OptionalLong.empty();
    }

    /** 当前用户 ID；未认证时抛 401。 */
    public static long requireId() {
        return id().orElseThrow(() -> new BizException(CommonErrorCode.UNAUTHORIZED, "未认证或登录已失效"));
    }
}
