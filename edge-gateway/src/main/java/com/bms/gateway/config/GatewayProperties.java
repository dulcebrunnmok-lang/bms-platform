package com.bms.gateway.config;

import java.nio.file.Path;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 网关运行配置（application.yml 的 {@code bms.gateway}）。
 *
 * <p>Client ID 固定为 {@code gw-{projectCode}-{gatewayCode}}（mqtt-protocol 1），
 * 与 mTLS 证书 CN 一致。
 */
@ConfigurationProperties(prefix = "bms.gateway")
public class GatewayProperties {

    /** 项目编码（主题 {p}）。 */
    private String projectCode = "p1";

    /** 网关编码（主题 {gw}，同时用于 MQTT Client ID）。 */
    private String gatewayCode = "gw-1";

    /** 平台地址：配置拉取走 HTTPS + mTLS。 */
    private String platformBaseUrl = "https://127.0.0.1:8443";

    private Duration connectTimeout = Duration.ofSeconds(10);

    private Duration requestTimeout = Duration.ofSeconds(30);

    /** 本地缓存目录（SQLite）。 */
    private Path dataDir = Path.of("data");

    /** 状态心跳周期。 */
    private Duration statusInterval = Duration.ofSeconds(30);

    /** 补传速率上限（点/秒）。 */
    private int backfillRatePerSecond = 2000;

    /** 断线缓存保留时长（超出后按时间先后淘汰）。 */
    private Duration backfillRetention = Duration.ofHours(72);

    /** 调试模式：开启后收到控制指令只记录日志并返回模拟回执，不写现场设备（control-safety.md 9）。 */
    private boolean debug;

    /** 数据打包。 */
    private Batch batch = new Batch();

    /** MQTT 连接。 */
    private Mqtt mqtt = new Mqtt();

    public static class Batch {

        /** 单条消息最多点数（mqtt-protocol 4）。 */
        private int maxPoints = 1000;

        /** 攒批最大等待。 */
        private Duration flushInterval = Duration.ofSeconds(1);

        public int getMaxPoints() {
            return maxPoints;
        }

        public void setMaxPoints(int maxPoints) {
            this.maxPoints = maxPoints;
        }

        public Duration getFlushInterval() {
            return flushInterval;
        }

        public void setFlushInterval(Duration flushInterval) {
            this.flushInterval = flushInterval;
        }
    }

    public static class Mqtt {

        private String brokerUrl = "ssl://127.0.0.1:8883";

        private String username;

        private String password;

        /** CA 证书（PEM）。 */
        private String caFile;

        /** 客户端证书（PEM）。 */
        private String certFile;

        /** 客户端私钥（PKCS#8 PEM）。 */
        private String keyFile;

        private int keepAliveSeconds = 30;

        private int qos = 1;

        public String getBrokerUrl() {
            return brokerUrl;
        }

        public void setBrokerUrl(String brokerUrl) {
            this.brokerUrl = brokerUrl;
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

        public String getCaFile() {
            return caFile;
        }

        public void setCaFile(String caFile) {
            this.caFile = caFile;
        }

        public String getCertFile() {
            return certFile;
        }

        public void setCertFile(String certFile) {
            this.certFile = certFile;
        }

        public String getKeyFile() {
            return keyFile;
        }

        public void setKeyFile(String keyFile) {
            this.keyFile = keyFile;
        }

        public int getKeepAliveSeconds() {
            return keepAliveSeconds;
        }

        public void setKeepAliveSeconds(int keepAliveSeconds) {
            this.keepAliveSeconds = keepAliveSeconds;
        }

        public int getQos() {
            return qos;
        }

        public void setQos(int qos) {
            this.qos = qos;
        }
    }

    public String getProjectCode() {
        return projectCode;
    }

    public void setProjectCode(String projectCode) {
        this.projectCode = projectCode;
    }

    public String getGatewayCode() {
        return gatewayCode;
    }

    public void setGatewayCode(String gatewayCode) {
        this.gatewayCode = gatewayCode;
    }

    public String getPlatformBaseUrl() {
        return platformBaseUrl;
    }

    public void setPlatformBaseUrl(String platformBaseUrl) {
        this.platformBaseUrl = platformBaseUrl;
    }

    public Duration getConnectTimeout() {
        return connectTimeout;
    }

    public void setConnectTimeout(Duration connectTimeout) {
        this.connectTimeout = connectTimeout;
    }

    public Duration getRequestTimeout() {
        return requestTimeout;
    }

    public void setRequestTimeout(Duration requestTimeout) {
        this.requestTimeout = requestTimeout;
    }

    public Path getDataDir() {
        return dataDir;
    }

    public void setDataDir(Path dataDir) {
        this.dataDir = dataDir;
    }

    public Duration getStatusInterval() {
        return statusInterval;
    }

    public void setStatusInterval(Duration statusInterval) {
        this.statusInterval = statusInterval;
    }

    public int getBackfillRatePerSecond() {
        return backfillRatePerSecond;
    }

    public void setBackfillRatePerSecond(int backfillRatePerSecond) {
        this.backfillRatePerSecond = backfillRatePerSecond;
    }

    public Duration getBackfillRetention() {
        return backfillRetention;
    }

    public void setBackfillRetention(Duration backfillRetention) {
        this.backfillRetention = backfillRetention;
    }

    public boolean isDebug() {
        return debug;
    }

    public void setDebug(boolean debug) {
        this.debug = debug;
    }

    public Batch getBatch() {
        return batch;
    }

    public void setBatch(Batch batch) {
        this.batch = batch;
    }

    public Mqtt getMqtt() {
        return mqtt;
    }

    public void setMqtt(Mqtt mqtt) {
        this.mqtt = mqtt;
    }

    /** MQTT Client ID：{@code gw-{projectCode}-{gatewayCode}}。 */
    public String clientId() {
        return "gw-" + projectCode + "-" + gatewayCode;
    }

    /** 主题前缀 {@code {p}/{gw}}。 */
    public String topicPrefix() {
        return projectCode + "/" + gatewayCode;
    }
}
