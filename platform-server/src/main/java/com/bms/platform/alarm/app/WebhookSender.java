package com.bms.platform.alarm.app;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 机器人 Webhook 发送器（企业微信 / 钉钉共用的 HTTP 部分）。
 *
 * <p>目标地址来自通知策略的 targets，只接受 http(s)；3 秒超时，失败重试一次，
 * 仍然失败时只记录日志，不影响告警本身的处理流程。
 */
@Component
public class WebhookSender {

    private static final Logger log = LoggerFactory.getLogger(WebhookSender.class);

    private static final Duration TIMEOUT = Duration.ofSeconds(3);

    private final ObjectMapper objectMapper;

    private final HttpClient client;

    public WebhookSender(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.client = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
    }

    /** 是否为可发送的机器人地址（通知策略里其它 target 是手机号或用户 ID）。 */
    public static boolean isWebhookUrl(String target) {
        if (target == null) {
            return false;
        }
        String trimmed = target.trim().toLowerCase();
        return trimmed.startsWith("http://") || trimmed.startsWith("https://");
    }

    /**
     * POST 一段 JSON 到目标地址。
     *
     * @return 是否发送成功（HTTP 2xx）
     */
    public boolean post(String url, Object payload) {
        String body;
        try {
            body = objectMapper.writeValueAsString(payload);
        } catch (Exception ex) {
            log.warn("通知内容序列化失败 url={}", url, ex);
            return false;
        }
        for (int attempt = 1; attempt <= 2; attempt++) {
            try {
                HttpRequest request = HttpRequest.newBuilder(URI.create(url.trim()))
                        .timeout(TIMEOUT)
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(body))
                        .build();
                HttpResponse<String> response = client.send(request,
                        HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() >= 200 && response.statusCode() < 300) {
                    log.info("Webhook 发送成功 url={} 第 {} 次", url, attempt);
                    return true;
                }
                log.warn("Webhook 返回非 2xx url={} status={} 第 {} 次", url, response.statusCode(),
                        attempt);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return false;
            } catch (Exception ex) {
                log.warn("Webhook 发送异常 url={} 第 {} 次：{}", url, attempt, ex.getMessage());
            }
        }
        return false;
    }
}
