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
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

/**
 * 幂等键过滤器（api-design.md 1.1）：带 {@code Idempotency-Key} 的写请求只会被执行一次。
 *
 * <p>行为：
 * <ul>
 *   <li>同一 key 已完成：直接重放原响应，并带 {@code Idempotency-Replayed: true}；</li>
 *   <li>同一 key 正在处理：返回 409；</li>
 *   <li>第一次执行失败（非 2xx）：释放 key，允许用同一 key 重试。</li>
 * </ul>
 *
 * <p>key 的作用域包含项目、用户、方法与路径，避免不同接口互相影响。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class IdempotencyKeyFilter extends OncePerRequestFilter {

    public static final String HEADER = "Idempotency-Key";

    public static final String REPLAYED_HEADER = "Idempotency-Replayed";

    /** 由容器根据实际响应计算，不能从缓存中重放。 */
    private static final Set<String> SKIPPED_HEADERS =
            Set.of("content-length", "date", "transfer-encoding", "set-cookie", "connection");

    private static final Logger log = LoggerFactory.getLogger(IdempotencyKeyFilter.class);

    private final IdempotencyStore store;
    private final Duration ttl;
    private final ObjectMapper objectMapper;

    public IdempotencyKeyFilter(IdempotencyStore store,
            @Value("${bms.idempotency.ttl:24h}") Duration ttl,
            ObjectMapper objectMapper) {
        this.store = store;
        this.ttl = ttl;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String method = request.getMethod();
        return !"POST".equals(method) && !"PUT".equals(method) && !"PATCH".equals(method);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String rawKey = request.getHeader(HEADER);
        if (rawKey == null || rawKey.isBlank()) {
            chain.doFilter(request, response);
            return;
        }

        String key = scopedKey(request, rawKey.trim());
        Optional<StoredResponse> cached = store.completed(key);
        if (cached.isPresent()) {
            replay(response, cached.get());
            return;
        }
        if (!store.tryStart(key, ttl)) {
            writeConflict(response);
            return;
        }

        ContentCachingResponseWrapper wrapper = new ContentCachingResponseWrapper(response);
        try {
            chain.doFilter(request, wrapper);
            int status = wrapper.getStatus();
            if (status >= 200 && status < 300) {
                store.complete(key, new StoredResponse(status, wrapper.getContentType(),
                        replayableHeaders(wrapper), wrapper.getContentAsByteArray()), ttl);
            } else {
                store.release(key);
            }
        } catch (ServletException | IOException | RuntimeException ex) {
            store.release(key);
            throw ex;
        } finally {
            wrapper.copyBodyToResponse();
        }
    }

    /** 收集需要随重放一起返回的响应头，跳过容器生成的头部。 */
    private static Map<String, List<String>> replayableHeaders(ContentCachingResponseWrapper wrapper) {
        Map<String, List<String>> headers = new LinkedHashMap<>();
        for (String name : wrapper.getHeaderNames()) {
            if (SKIPPED_HEADERS.contains(name.toLowerCase(Locale.ROOT))) {
                continue;
            }
            headers.put(name, List.copyOf(wrapper.getHeaders(name)));
        }
        return headers;
    }

    private String scopedKey(HttpServletRequest request, String key) {
        String projectId = TenantContext.projectId().map(String::valueOf).orElse("0");
        String userId = TenantContext.current().map(tenant -> String.valueOf(tenant.userId())).orElse("anonymous");
        return String.join(":", "idem", projectId, userId, request.getMethod(), request.getRequestURI(), key);
    }

    private void replay(HttpServletResponse response, StoredResponse stored) throws IOException {
        log.debug("重放幂等响应 status={}", stored.status());
        response.setStatus(stored.status());
        stored.headers().forEach((name, values) -> values.forEach(value -> response.addHeader(name, value)));
        if (stored.contentType() != null) {
            response.setContentType(stored.contentType());
        }
        response.setHeader(REPLAYED_HEADER, "true");
        response.getOutputStream().write(stored.body());
    }

    private void writeConflict(HttpServletResponse response) throws IOException {
        ProblemDetail problem = Problems.of(CommonErrorCode.CONFLICT,
                "相同 Idempotency-Key 的请求正在处理中，请稍后重试");
        response.setStatus(CommonErrorCode.CONFLICT.status().value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), problem);
    }
}
