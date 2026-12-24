package com.bms.ingest.config;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 数据接入服务配置（mqtt-protocol.md 2、5，domain-model 第 11 节）。
 *
 * <p>敏感信息（数据库密码、MQTT 密码）通过环境变量注入（dev-conventions 第 7 节）。
 */
@ConfigurationProperties(prefix = "bms.ingest")
public class IngestProperties {

    private final Mqtt mqtt = new Mqtt();

    /** 点位与网关元数据（PostgreSQL，只读）。 */
    private final Metadata metadata = new Metadata();

    /** 时序库（TDengine）。 */
    private final Timeseries timeseries = new Timeseries();

    /** 元数据缓存刷新周期。 */
    private Duration catalogRefreshInterval = Duration.ofSeconds(30);

    /** STALE 扫描周期（domain-model 7.3）。 */
    private Duration staleScanInterval = Duration.ofSeconds(30);

    /** 网关离线扫描周期（mqtt-protocol.md 5.2）。 */
    private Duration gatewayScanInterval = Duration.ofSeconds(30);

    /** 心跳超时判定：90 秒内未收到任何心跳即离线。 */
    private Duration gatewayOfflineTimeout = Duration.ofSeconds(90);

    /** MGET 批量大小（domain-model 第 11 节：每批不超过 2000 个键）。 */
    private int snapshotBatchSize = 2000;

    /** 变化事件流近似长度上限（domain-model 第 11 节：建议 100 万条）。 */
    private long changeStreamMaxLength = 1_000_000L;

    public Mqtt getMqtt() {
        return mqtt;
    }

    public Metadata getMetadata() {
        return metadata;
    }

    public Timeseries getTimeseries() {
        return timeseries;
    }

    public Duration getCatalogRefreshInterval() {
        return catalogRefreshInterval;
    }

    public void setCatalogRefreshInterval(Duration catalogRefreshInterval) {
        this.catalogRefreshInterval = catalogRefreshInterval;
    }

    public Duration getStaleScanInterval() {
        return staleScanInterval;
    }

    public void setStaleScanInterval(Duration staleScanInterval) {
        this.staleScanInterval = staleScanInterval;
    }

    public Duration getGatewayScanInterval() {
        return gatewayScanInterval;
    }

    public void setGatewayScanInterval(Duration gatewayScanInterval) {
        this.gatewayScanInterval = gatewayScanInterval;
    }

    public Duration getGatewayOfflineTimeout() {
        return gatewayOfflineTimeout;
    }

    public void setGatewayOfflineTimeout(Duration gatewayOfflineTimeout) {
        this.gatewayOfflineTimeout = gatewayOfflineTimeout;
    }

    public int getSnapshotBatchSize() {
        return snapshotBatchSize;
    }

    public void setSnapshotBatchSize(int snapshotBatchSize) {
        this.snapshotBatchSize = snapshotBatchSize;
    }

    public long getChangeStreamMaxLength() {
        return changeStreamMaxLength;
    }

    public void setChangeStreamMaxLength(long changeStreamMaxLength) {
        this.changeStreamMaxLength = changeStreamMaxLength;
    }

    /** MQTT 消费配置。 */
    public static class Mqtt {

        private boolean enabled = true;
        private String brokerUrl = "tcp://localhost:1883";
        /** 平台服务 Client ID 格式 {@code svc-{服务名}-{实例ID}}；默认随机实例 ID，保证多实例不冲突。 */
        private String clientId = "svc-ingest-" + UUID.randomUUID().toString().substring(0, 8);
        private String username;
        private String password;
        /** 共享订阅组名（mqtt-protocol.md 2：M04 使用 ingest）。 */
        private String group = "ingest";
        private int qos = 1;
        private int keepAliveSeconds = 30;
        private Duration connectTimeout = Duration.ofSeconds(10);
        private Duration retryDelay = Duration.ofSeconds(5);

        /** 上行订阅：共享订阅保证多实例负载均衡（mqtt-protocol.md 第 2 节）。 */
        public Map<String, Integer> subscriptions() {
            Map<String, Integer> topics = new LinkedHashMap<>();
            topics.put("$share/" + group + "/+/+/data", qos);
            topics.put("$share/" + group + "/+/+/status", qos);
            return topics;
        }

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getBrokerUrl() {
            return brokerUrl;
        }

        public void setBrokerUrl(String brokerUrl) {
            this.brokerUrl = brokerUrl;
        }

        public String getClientId() {
            return clientId;
        }

        public void setClientId(String clientId) {
            this.clientId = clientId;
        }

        public String getUsername() {
            return username;
        }

        public void setUsername(String username) {
            this.username = username;
        }

        public String getPassword() {
            return password;
        }

        public void setPassword(String password) {
            this.password = password;
        }

        public String getGroup() {
            return group;
        }

        public void setGroup(String group) {
            this.group = group;
        }

        public int getQos() {
            return qos;
        }

        public void setQos(int qos) {
            this.qos = qos;
        }

        public int getKeepAliveSeconds() {
            return keepAliveSeconds;
        }

        public void setKeepAliveSeconds(int keepAliveSeconds) {
            this.keepAliveSeconds = keepAliveSeconds;
        }

        public Duration getConnectTimeout() {
            return connectTimeout;
        }

        public void setConnectTimeout(Duration connectTimeout) {
            this.connectTimeout = connectTimeout;
        }

        public Duration getRetryDelay() {
            return retryDelay;
        }

        public void setRetryDelay(Duration retryDelay) {
            this.retryDelay = retryDelay;
        }
    }

    /** 元数据库（PostgreSQL）连接。 */
    public static class Metadata {

        private String jdbcUrl = "jdbc:postgresql://localhost:5432/bms";
        private String username = "bms";
        private String password = "bms";

        public String getJdbcUrl() {
            return jdbcUrl;
        }

        public void setJdbcUrl(String jdbcUrl) {
            this.jdbcUrl = jdbcUrl;
        }

        public String getUsername() {
            return username;
        }

        public void setUsername(String username) {
            this.username = username;
        }

        public String getPassword() {
            return password;
        }

        public void setPassword(String password) {
            this.password = password;
        }
    }

    /** 时序库（TDengine taosAdapter REST 协议）连接。 */
    public static class Timeseries {

        private String jdbcUrl = "jdbc:TAOS-RS://localhost:6041/bms_raw";
        private String username = "root";
        private String password = "taosdata";

        public String getJdbcUrl() {
            return jdbcUrl;
        }

        public void setJdbcUrl(String jdbcUrl) {
            this.jdbcUrl = jdbcUrl;
        }

        public String getUsername() {
            return username;
        }

        public void setUsername(String username) {
            this.username = username;
        }

        public String getPassword() {
            return password;
        }

        public void setPassword(String password) {
            this.password = password;
        }
    }
}
