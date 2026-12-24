package com.bms.platform.shared.web;

import com.bms.platform.shared.error.CommonErrorCode;
import com.bms.platform.shared.error.Problems;
import com.bms.platform.shared.tenant.TenantContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 项目上下文过滤器：读取请求头 {@code X-Project-Id} 写入 {@link TenantContext}（api-design.md 1.1）。
 *
 * <p>请求头缺失时不建立上下文，由真正需要租户的查询报 400；请求头非法时直接返回 400 Problem Details。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class TenantContextFilter extends OncePerRequestFilter {

    public static final String PROJECT_HEADER = "X-Project-Id";

    /** MDC 键名，供 JSON 日志输出 projectId（dev-conventions.md 3.4）。 */
    public static final String MDC_PROJECT_ID = "projectId";

    private final ObjectMapper objectMapper;

    public TenantContextFilter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String raw = request.getHeader(PROJECT_HEADER);
        if (raw == null || raw.isBlank()) {
            chain.doFilter(request, response);
            return;
        }
        long projectId;
        try {
            projectId = Long.parseLong(raw.trim());
        } catch (NumberFormatException ex) {
            writeBadRequest(response, "请求头 X-Project-Id 不是合法的项目 ID");
            return;
        }
        TenantContext.setProjectId(projectId);
        MDC.put(MDC_PROJECT_ID, Long.toString(projectId));
        try {
            chain.doFilter(request, response);
        } finally {
            TenantContext.clear();
            MDC.remove(MDC_PROJECT_ID);
        }
    }

    private void writeBadRequest(HttpServletResponse response, String detail) throws IOException {
        ProblemDetail problem = Problems.of(CommonErrorCode.VALIDATION_FAILED, detail);
        response.setStatus(CommonErrorCode.VALIDATION_FAILED.status().value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), problem);
    }
}
