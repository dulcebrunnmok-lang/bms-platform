package com.bms.platform.alarm.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.bms.platform.alarm.app.view.AlarmEventView;
import com.bms.platform.alarm.domain.AlarmStatus;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * 机器人 Webhook 渠道：targets 中的 http(s) 地址会收到 Markdown，失败重试一次，非 URL 目标跳过。
 */
class WebhookNotificationChannelTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    private final WebhookSender sender = new WebhookSender(objectMapper);

    private HttpServer server;

    private final StringBuilder lastBody = new StringBuilder();

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void wecom_shouldPostMarkdownToEachWebhookTarget() throws Exception {
        AtomicInteger hits = new AtomicInteger();
        serve(200, hits);
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/wecom";

        new WecomNotificationChannel(sender)
                .send(new NotificationMessage(event(), "夜间告警", false, List.of(url, "13800000000")));

        assertThat(hits.get()).isEqualTo(1);
        Map<String, Object> payload = objectMapper.readValue(lastBody.toString(), Map.class);
        assertThat(payload.get("msgtype")).isEqualTo("markdown");
        assertThat(markdownText(payload)).contains("送风温度超限").contains("点位：送风温度");
    }

    @Test
    void dingtalk_shouldPostTitleAndText() throws Exception {
        AtomicInteger hits = new AtomicInteger();
        serve(200, hits);
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/dingtalk";

        new DingtalkNotificationChannel(sender)
                .send(new NotificationMessage(event(), "夜间告警", true, List.of(url)));

        assertThat(hits.get()).isEqualTo(1);
        Map<String, Object> payload = objectMapper.readValue(lastBody.toString(), Map.class);
        Map<?, ?> markdown = (Map<?, ?>) payload.get("markdown");
        assertThat(markdown.get("title").toString()).contains("告警升级");
        assertThat(markdown.get("text").toString()).contains("夜间告警");
    }

    @Test
    void failedWebhook_shouldRetryOnce() throws Exception {
        AtomicInteger hits = new AtomicInteger();
        serve(500, hits);
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/broken";

        boolean sent = sender.post(url, Map.of("msgtype", "markdown"));

        assertThat(sent).isFalse();
        assertThat(hits.get()).isEqualTo(2);
    }

    @Test
    void targetsWithoutWebhookUrl_shouldBeSkipped() {
        // 没有可发送地址时不抛异常，也不外发任何请求。
        new WecomNotificationChannel(sender)
                .send(new NotificationMessage(event(), "夜间告警", false, List.of("13800000000")));
    }

    @Test
    void isWebhookUrl_shouldOnlyAcceptHttpAndHttps() {
        assertThat(WebhookSender.isWebhookUrl("https://qyapi.weixin.qq.com/cgi-bin/webhook/send?key=1"))
                .isTrue();
        assertThat(WebhookSender.isWebhookUrl(" HTTP://127.0.0.1:8080/hook ")).isTrue();
        assertThat(WebhookSender.isWebhookUrl("13800000000")).isFalse();
        assertThat(WebhookSender.isWebhookUrl(null)).isFalse();
    }

    /** 起一个本地 HTTP 服务，记录最近一次请求体到 lastBody 与请求次数。 */
    private void serve(int status, AtomicInteger hits) throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            hits.incrementAndGet();
            lastBody.setLength(0);
            lastBody.append(new String(exchange.getRequestBody().readAllBytes(),
                    StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(status, -1);
            exchange.close();
        });
        server.start();
    }

    private static String markdownText(Map<String, Object> payload) {
        Map<?, ?> markdown = (Map<?, ?>) payload.get("markdown");
        return markdown.get("content").toString();
    }

    private static AlarmEventView event() {
        return new AlarmEventView(2001L, 1L, 11L, 9001L, 700L, 10L, 501L, 1,
                AlarmStatus.ACTIVE_UNACK, 31.5, OffsetDateTime.now(), null, null, null, null, null, 2,
                "RULE", null, null, "送风温度超限", "送风温度");
    }
}

