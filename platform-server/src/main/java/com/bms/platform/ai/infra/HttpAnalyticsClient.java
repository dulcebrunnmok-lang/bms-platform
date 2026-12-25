package com.bms.platform.ai.infra;

import com.bms.platform.ai.app.AnalyticsClient;
import com.bms.platform.energy.api.EnergyReportApi;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * {@link AnalyticsClient} 的 HTTP 实现：POST {analytics-url}/detect。
 *
 * <p>分析服务不可达时抛出让调用方降级，平台核心功能不受影响。
 */
@Service
public class HttpAnalyticsClient implements AnalyticsClient {

    private final ObjectMapper objectMapper;

    private final String baseUrl;

    private final HttpClient client;

    public HttpAnalyticsClient(ObjectMapper objectMapper,
            @Value("${bms.ai.analytics-url:http://analytics-service:8000}") String baseUrl) {
        this.objectMapper = objectMapper;
        this.baseUrl = baseUrl;
        this.client = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(1500)).build();
    }

    @Override
    public List<Detected> detect(long projectId, List<EnergyReportApi.HourlyUsageRow> usage,
            List<WeatherSample> weather) {
        Map<String, Object> payload = new LinkedHashMap<>();
        List<Map<String, Object>> points = usage.stream()
                .map(row -> Map.<String, Object>of("ts", row.hourStart().toInstant().toEpochMilli(),
                        "usage", row.usage() == null ? BigDecimal.ZERO : row.usage()))
                .toList();
        payload.put("series", List.of(Map.of("meter_id", "PROJECT", "points", points)));
        payload.put("weather", weather.stream()
                .map(sample -> Map.of("ts", sample.ts(), "temp", sample.temp())).toList());
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/detect"))
                    .timeout(Duration.ofMillis(5000))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload)))
                    .build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new IllegalStateException("analytics-service 返回 HTTP " + response.statusCode());
            }
            JsonNode root = objectMapper.readTree(response.body());
            List<Detected> detected = new ArrayList<>();
            for (JsonNode item : root.path("anomalies")) {
                detected.add(new Detected(item.path("meterId").asText(),
                        Instant.ofEpochMilli(item.path("ts").asLong()),
                        decimal(item.path("expected")), decimal(item.path("actual")),
                        decimal(item.path("score")), item.path("reason").asText(null)));
            }
            return detected;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("AI 检测被中断", ex);
        } catch (Exception ex) {
            throw new IllegalStateException("AI 检测调用失败：" + ex.getMessage(), ex);
        }
    }

    private static BigDecimal decimal(JsonNode node) {
        return node == null || node.isMissingNode() || node.isNull() ? null
                : BigDecimal.valueOf(node.asDouble());
    }
}
