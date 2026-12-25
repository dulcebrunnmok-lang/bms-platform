package com.bms.platform.strategy.infra.security;

import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.error.CommonErrorCode;
import java.util.OptionalLong;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * 当前登录用户（principal 为 JWT）。
 */
public final class StrategyActor {

    private StrategyActor() {
    }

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

    public static long requireId() {
        return id().orElseThrow(() -> new BizException(CommonErrorCode.UNAUTHORIZED, "未认证或登录已失效"));
    }
}
