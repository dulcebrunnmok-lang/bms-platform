package com.bms.gateway.core;

import com.bms.gateway.config.GatewayProperties;
import com.bms.gateway.config.TlsSupport;
import com.bms.gateway.model.GatewayConfig;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 配置拉取（mqtt-protocol 第 6 节、修订 B1）：HTTPS + mTLS，平台不向 OT 区开放入站端口。
 */
public final class ConfigClient {

    private final GatewayProperties properties;

    private final ObjectMapper objectMapper;

    private final HttpClient httpClient;

    public ConfigClient(GatewayProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        HttpClient.Builder builder = HttpClient.newBuilder()
                .connectTimeout(properties.getConnectTimeout());
        GatewayProperties.Mqtt mqtt = properties.getMqtt();
        if (mqtt.getCaFile() != null && mqtt.getCertFile() != null && mqtt.getKeyFile() != null) {
            builder.sslContext(TlsSupport.create(mqtt.getCaFile(), mqtt.getCertFile(), mqtt.getKeyFile()));
        }
        this.httpClient = builder.build();
    }

    public FetchResult fetch(long knownVersion) throws IOException, InterruptedException {
        String baseUrl = properties.getPlatformBaseUrl().replaceAll("/+$", "");
        URI uri = URI.create(baseUrl + "/gw-api/v1/config?version=" + knownVersion);
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(properties.getRequestTimeout())
                .header("Accept", "application/json")
                .GET()
                .build();
        HttpResponse<byte[]> response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
        if (response.statusCode() == 401 || response.statusCode() == 403) {
            throw new ConfigFetchException("CERT_UNAUTHORIZED", "网关证书未注册或已失效");
        }
        if (response.statusCode() == 404) {
            throw new ConfigFetchException("GATEWAY_NOT_FOUND", "平台不存在该网关或网关已停用");
        }
        if (response.statusCode() != 200) {
            throw new ConfigFetchException("CONFIG_FETCH_FAILED", "配置接口返回 " + response.statusCode());
        }
        GatewayConfig config = objectMapper.readValue(response.body(), GatewayConfig.class);
        long serverTime = response.headers().firstValue("Date")
                .map(ConfigClient::parseHttpDate)
                .orElse(0L);
        return new FetchResult(config, serverTime);
    }

    private static long parseHttpDate(String value) {
        try {
            return ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli();
        } catch (RuntimeException ex) {
            return 0L;
        }
    }

    public record FetchResult(GatewayConfig config, long serverTimeMs) {
    }

    /** 配置拉取失败（保留旧配置并回执 REJECTED）。 */
    public static final class ConfigFetchException extends IOException {

        private final String code;

        public ConfigFetchException(String code, String message) {
            super(message);
            this.code = code;
        }

        public String code() {
            return code;
        }
    }
}
