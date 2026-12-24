package com.bms.platform.control.infra;

import java.time.Duration;
import java.util.UUID;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 控制模块配置（control-safety.md 第 4、5 节）。
 *
 * <p>敏感信息（MQTT 密码）通过环境变量注入（dev-conventions 第 7 节）。
 */
@ConfigurationProperties(prefix = "bms.control")
public class ControlProperties {

    private final Mqtt mqtt = new Mqtt();

    /** 二次确认令牌有效期，默认 60 秒（control-safety.md 4.1）。 */
    private Duration confirmTokenTtl = Duration.ofSeconds(60);

    /** 点位指令锁的兜底过期时间，默认 60 秒。 */
    private Duration pointLockTtl = Duration.ofSeconds(60);

    /** 指令过期时间（下发时间 + 该值），默认 30 秒。 */
    private Duration commandExpire = Duration.ofSeconds(30);

    public Mqtt getMqtt() {
        return mqtt;
    }

    public Duration getConfirmTokenTtl() {
        return confirmTokenTtl;
    }

    public void setConfirmTokenTtl(Duration confirmTokenTtl) {
        this.confirmTokenTtl = confirmTokenTtl;
    }

    public Duration getPointLockTtl() {
        return pointLockTtl;
    }

    public void setPointLockTtl(Duration pointLockTtl) {
        this.pointLockTtl = pointLockTtl;
    }

    public Duration getCommandExpire() {
        return commandExpire;
    }

    public void setCommandExpire(Duration commandExpire) {
        this.commandExpire = commandExpire;
    }

    /** MQTT 连接配置：M06 使用共享订阅 {@code $share/control/+/+/cmd/ack}。 */
    public static class Mqtt {

        private boolean enabled = true;
        private String brokerUrl = "tcp://localhost:1883";
        private String clientId = "svc-control-" + UUID.randomUUID().toString().substring(0, 8);
        private String username;
        private String password;
        private String group = "control";
        private int qos = 1;
        private int keepAliveSeconds = 30;
        private Duration connectTimeout = Duration.ofSeconds(10);
        private Duration retryDelay = Duration.ofSeconds(5);

        /** 回执共享订阅主题（mqtt-protocol.md 第 2 节）。 */
        public String ackTopic() {
            return "$share/" + group + "/+/+/cmd/ack";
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
}
