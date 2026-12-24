package com.bms.platform.control.infra;

import com.bms.platform.control.app.CommandAckService;
import java.nio.charset.StandardCharsets;
import org.eclipse.paho.mqttv5.client.IMqttToken;
import org.eclipse.paho.mqttv5.client.MqttCallback;
import org.eclipse.paho.mqttv5.client.MqttClient;
import org.eclipse.paho.mqttv5.client.MqttConnectionOptions;
import org.eclipse.paho.mqttv5.client.MqttDisconnectResponse;
import org.eclipse.paho.mqttv5.client.persist.MemoryPersistence;
import org.eclipse.paho.mqttv5.common.MqttException;
import org.eclipse.paho.mqttv5.common.MqttMessage;
import org.eclipse.paho.mqttv5.common.packet.MqttProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/**
 * 指令回执的 MQTT 消费端：共享订阅 {@code $share/control/+/+/cmd/ack}（mqtt-protocol.md 第 2 节）。
 *
 * <p>连接失败不阻塞启动：后台虚拟线程持续重试；回执丢失由超时任务兜底（TIMEOUT）。
 */
@Component
@ConditionalOnProperty(name = "bms.control.mqtt.enabled", havingValue = "true")
public class MqttAckSubscriber implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(MqttAckSubscriber.class);

    private final ControlProperties properties;

    private final CommandAckService ackService;

    private volatile MqttClient client;

    private volatile boolean running;

    private Thread connector;

    public MqttAckSubscriber(ControlProperties properties, CommandAckService ackService) {
        this.properties = properties;
        this.ackService = ackService;
    }

    @Override
    public synchronized void start() {
        if (running) {
            return;
        }
        running = true;
        connector = Thread.ofVirtual().name("control-mqtt-ack").start(this::connectLoop);
    }

    private void connectLoop() {
        while (running) {
            try {
                connect();
                return;
            } catch (MqttException | RuntimeException ex) {
                log.warn("连接 MQTT（回执）失败，{} 毫秒后重试：{}",
                        properties.getMqtt().getRetryDelay().toMillis(), ex.getMessage());
                sleep();
            }
        }
    }

    private void sleep() {
        try {
            Thread.sleep(properties.getMqtt().getRetryDelay().toMillis());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private void connect() throws MqttException {
        ControlProperties.Mqtt mqtt = properties.getMqtt();
        MqttClient newClient = new MqttClient(mqtt.getBrokerUrl(), mqtt.getClientId() + "-ack",
                new MemoryPersistence());
        MqttConnectionOptions options = new MqttConnectionOptions();
        options.setServerURIs(new String[] {mqtt.getBrokerUrl()});
        options.setCleanStart(false);
        options.setSessionExpiryInterval(3_600L);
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
        newClient.setCallback(new Callback());
        newClient.connect(options);
        newClient.subscribe(mqtt.ackTopic(), mqtt.getQos());
        client = newClient;
        log.info("MQTT 回执订阅已建立：{} topic={}", mqtt.getBrokerUrl(), mqtt.ackTopic());
    }

    @Override
    public synchronized void stop() {
        running = false;
        if (connector != null) {
            connector.interrupt();
            connector = null;
        }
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
            log.warn("关闭 MQTT 回执连接失败：{}", ex.getMessage());
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    /** 回执处理失败不阻塞后续消息：记日志后由超时任务兜底。 */
    private final class Callback implements MqttCallback {

        @Override
        public void disconnected(MqttDisconnectResponse disconnectResponse) {
            log.warn("MQTT 回执连接断开：{}", disconnectResponse.getReasonString());
        }

        @Override
        public void mqttErrorOccurred(MqttException exception) {
            log.warn("MQTT 回执通道异常：{}", exception.getMessage());
        }

        @Override
        public void messageArrived(String topic, MqttMessage message) {
            try {
                ackService.handle(new String(message.getPayload(), StandardCharsets.UTF_8));
            } catch (RuntimeException ex) {
                log.error("处理控制回执失败 topic={}", topic, ex);
            }
        }

        @Override
        public void deliveryComplete(IMqttToken token) {
            // QoS1 下行不需要处理
        }

        @Override
        public void connectComplete(boolean reconnect, String serverURI) {
            if (reconnect) {
                log.info("MQTT 回执通道重连成功：{}", serverURI);
            }
        }

        @Override
        public void authPacketArrived(int reasonCode, MqttProperties mqttProperties) {
            // 一期不使用 MQTT AUTH
        }
    }
}
