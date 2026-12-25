package com.bms.platform.ops.app;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * 服务健康（M12）：数据库与 Redis 探活，AI 服务可选探活。
 *
 * <p>AI 服务停止只会让该条目变为 DOWN，不影响其他条目与平台功能（architecture.md 3.3 第 7 条）。
 */
@Service
public class OpsHealthService {

    private static final String VERSION = "1.0.0";

    private final JdbcTemplate jdbcTemplate;

    private final StringRedisTemplate redis;

    private final String analyticsHealthUrl;

    public OpsHealthService(JdbcTemplate jdbcTemplate, StringRedisTemplate redis,
            @Value("${bms.ops.analytics-health-url:}") String analyticsHealthUrl) {
        this.jdbcTemplate = jdbcTemplate;
        this.redis = redis;
        this.analyticsHealthUrl = analyticsHealthUrl;
    }

    public List<ServiceHealth> health() {
        OffsetDateTime checkedAt = OffsetDateTime.now(ZoneOffset.UTC);
        List<ServiceHealth> services = new ArrayList<>();
        services.add(new ServiceHealth("platform-server", "UP", VERSION, checkedAt));
        services.add(probeDatabase(checkedAt));
        services.add(probeRedis(checkedAt));
        services.add(probeAnalytics(checkedAt));
        return services;
    }

    private ServiceHealth probeDatabase(OffsetDateTime checkedAt) {
        try {
            jdbcTemplate.queryForObject("SELECT 1", Integer.class);
            return new ServiceHealth("postgresql", "UP", null, checkedAt);
        } catch (RuntimeException ex) {
            return new ServiceHealth("postgresql", "DOWN", null, checkedAt);
        }
    }

    private ServiceHealth probeRedis(OffsetDateTime checkedAt) {
        try {
            String pong = redis.getConnectionFactory().getConnection().ping();
            return new ServiceHealth("redis", "PONG".equalsIgnoreCase(pong) ? "UP" : "DEGRADED",
                    null, checkedAt);
        } catch (RuntimeException ex) {
            return new ServiceHealth("redis", "DOWN", null, checkedAt);
        }
    }

    private ServiceHealth probeAnalytics(OffsetDateTime checkedAt) {
        if (analyticsHealthUrl == null || analyticsHealthUrl.isBlank()) {
            return new ServiceHealth("analytics-service", "DEGRADED", null, checkedAt);
        }
        try {
            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(800)).build();
            HttpRequest request = HttpRequest.newBuilder(URI.create(analyticsHealthUrl.trim()))
                    .timeout(Duration.ofMillis(800)).GET().build();
            HttpResponse<String> response = client.send(request,
                    HttpResponse.BodyHandlers.ofString());
            return new ServiceHealth("analytics-service", response.statusCode() == 200 ? "UP" : "DEGRADED",
                    null, checkedAt);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return new ServiceHealth("analytics-service", "DOWN", null, checkedAt);
        } catch (Exception ex) {
            return new ServiceHealth("analytics-service", "DOWN", null, checkedAt);
        }
    }

    /**
     * @param service 服务名
     * @param status  UP / DEGRADED / DOWN
     */
    public record ServiceHealth(String service, String status, String version,
            OffsetDateTime checkedAt) {
    }
}
