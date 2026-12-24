package com.bms.platform.iam.infra.security;

import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.error.CommonErrorCode;
import java.util.List;
import java.util.OptionalLong;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * 当前登录用户（来自 Spring Security 上下文，principal 为 JWT）。
 *
 * <p>业务代码通过本类取用户 ID，不要直接依赖 SecurityContextHolder 的细节。
 */
public final class CurrentActor {

    private CurrentActor() {
    }

    /** 当前用户 ID；未认证时为空（登录、刷新等匿名接口）。 */
    public static OptionalLong id() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken jwtAuthentication
                && authentication.isAuthenticated()) {
            String subject = jwtAuthentication.getToken().getSubject();
            try {
                return OptionalLong.of(Long.parseLong(subject));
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

    /** 当前用户的权限码。 */
    public static List<String> permissions() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null) {
            return List.of();
        }
        return authentication.getAuthorities().stream()
                .map(Object::toString)
                .toList();
    }
}
