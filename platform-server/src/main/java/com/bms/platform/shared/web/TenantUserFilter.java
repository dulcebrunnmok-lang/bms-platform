package com.bms.platform.shared.web;

import com.bms.platform.shared.tenant.TenantContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 登录用户上下文过滤器：JWT 认证完成后把用户 ID 写入 {@link TenantContext}。
 *
 * <p>项目上下文由外层 {@link TenantContextFilter} 写入；本过滤器顺序排在 Spring Security 之后，
 * 只补充 userId，供 AI、报表、运维等模块在不直接依赖 IAM 的情况下判断当前用户。
 */
@Component
@Order(0)
public class TenantUserFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken jwt && authentication.isAuthenticated()
                && TenantContext.current().isPresent()) {
            try {
                TenantContext.setUserId(Long.parseLong(jwt.getToken().getSubject()));
            } catch (NumberFormatException ignored) {
                // subject 不是数值时保持未登录语义
            }
        }
        chain.doFilter(request, response);
    }
}
