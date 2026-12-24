package com.bms.platform.control.infra;

import com.bms.platform.control.app.MqttPublisher;
import java.nio.charset.StandardCharsets;
import org.eclipse.paho.mqttv5.client.MqttClient;
import org.eclipse.paho.mqttv5.client.MqttConnectionOptions;
import org.eclipse.paho.mqttv5.client.persist.MemoryPersistence;
import org.eclipse.paho.mqttv5.common.MqttException;
import org.eclipse.paho.mqttv5.common.MqttMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

/**
 * 控制指令的 MQTT 发布端（mqtt-protocol.md 2、7.1）：主题 {@code {p}/{gw}/cmd}，QoS 1，不 Retain。
 *
 * <p>连接按需建立：首次发布失败会抛出异常，由应用服务把指令标记为 FAILED，
 * 不在平台侧缓存等网关恢复后重放（control-safety.md 7）。
 */
public class PahoMqttPublisher implements MqttPublisher, SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(PahoMqttPublisher.class);

    private final ControlProperties properties;

    private volatile MqttClient client;

    private volatile boolean running;

    public PahoMqttPublisher(ControlProperties properties) {
        this.properties = properties;
    }

    @Override
    public synchronized void publish(String topic, String payload) {
        try {
            ensureConnected();
            MqttMessage message = new MqttMessage(payload.getBytes(StandardCharsets.UTF_8));
            message.setQos(properties.getMqtt().getQos());
            message.setRetained(false);
            client.publish(topic, message);
        } catch (MqttException ex) {
            closeQuietly();
            throw new IllegalStateException("MQTT 发布失败：" + ex.getMessage(), ex);
        }
    }

    private void ensureConnected() throws MqttException {
        if (client != null && client.isConnected()) {
            return;
        }
        ControlProperties.Mqtt mqtt = properties.getMqtt();
        MqttClient newClient = new MqttClient(mqtt.getBrokerUrl(), mqtt.getClientId() + "-pub",
                new MemoryPersistence());
        MqttConnectionOptions options = new MqttConnectionOptions();
        options.setServerURIs(new String[] {mqtt.getBrokerUrl()});
        options.setCleanStart(true);
        options.setAutomaticReconnect(true);
        options.setKeepAliveInterval(mqtt.getKeepAliveSeconds());
        options.setConnectionTimeout((int) mqtt.getConnectTimeout().toSeconds());
        if (mqtt.getUsername() != null) {
            options.setUserName(mqtt.getUsername());
        }
        if (mqtt.getPassword() != null) {
            options.setPassword(mqtt.getPassword().getBytes(StandardCharsets.UTF_8));
        }
        newClient.setTimeToWait(10_000);
        newClient.connect(options);
        client = newClient;
    }

    private void closeQuietly() {
        MqttClient current = client;
        client = null;
        if (current == null) {
            return;
        }
        try {
            if (current.isConnected()) {
                current.disconnect();
            }
            current.close();
        } catch (MqttException ex) {
            log.debug("关闭 MQTT 发布连接失败：{}", ex.getMessage());
        }
    }

    @Override
    public void start() {
        running = true;
    }

    @Override
    public void stop() {
        running = false;
        closeQuietly();
    }

    @Override
    public boolean isRunning() {
        return running;
    }
}
