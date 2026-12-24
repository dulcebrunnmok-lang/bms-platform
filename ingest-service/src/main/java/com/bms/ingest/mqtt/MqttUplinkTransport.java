package com.bms.ingest.mqtt;

import com.bms.ingest.config.IngestProperties;
import java.nio.charset.StandardCharsets;
import java.util.Map;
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
import org.springframework.context.SmartLifecycle;

/**
 * 平台侧 MQTT 消费端点（mqtt-protocol.md 2、4、5）。
 *
 * <p>关键点：
 * <ol>
 *   <li>共享订阅 {@code $share/ingest/+/+/data} 与 {@code $share/ingest/+/+/status}，
 *       多实例自动负载均衡；</li>
 *   <li>手动 ACK：消息处理成功后才 ACK；处理失败保持未 ACK，
 *       配合 {@code cleanStart=false} 的持久会话等 Broker 重投，保证“任意 kill 一个实例数据不丢失”；</li>
 *   <li>连接失败不阻塞启动：后台虚拟线程按固定间隔重试，EMQX 未就绪时服务仍可启动。</li>
 * </ol>
 */
public final class MqttUplinkTransport implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(MqttUplinkTransport.class);

    private final IngestProperties properties;
    private final UplinkHandler handler;

    private volatile MqttClient client;
    private volatile boolean running;
    private Thread connector;

    public MqttUplinkTransport(IngestProperties properties, UplinkHandler handler) {
        this.properties = properties;
        this.handler = handler;
    }

    @Override
    public synchronized void start() {
        if (running) {
            return;
        }
        running = true;
        connector = Thread.ofVirtual().name("ingest-mqtt-connect").start(this::connectLoop);
    }

    private void connectLoop() {
        while (running) {
            try {
                connect();
                return;
            } catch (MqttException | RuntimeException ex) {
                log.warn("连接 MQTT 失败，{} 毫秒后重试：{}", properties.getMqtt().getRetryDelay().toMillis(),
                        ex.getMessage());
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
        IngestProperties.Mqtt mqtt = properties.getMqtt();
        MqttClient newClient = new MqttClient(mqtt.getBrokerUrl(), mqtt.getClientId(), new MemoryPersistence());
        MqttConnectionOptions options = new MqttConnectionOptions();
        options.setServerURIs(new String[] {mqtt.getBrokerUrl()});
        // 持久会话：实例重启后 Broker 继续投递未 ACK 的消息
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
        newClient.setManualAcks(true);
        newClient.setCallback(new Callback(newClient));
        newClient.connect(options);
        for (Map.Entry<String, Integer> subscription : mqtt.subscriptions().entrySet()) {
            newClient.subscribe(subscription.getKey(), subscription.getValue());
        }
        client = newClient;
        log.info("MQTT 已连接 {}，订阅 {}", mqtt.getBrokerUrl(), mqtt.subscriptions().keySet());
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
        if (current != null) {
            try {
                if (current.isConnected()) {
                    current.disconnect();
                }
                current.close();
            } catch (MqttException ex) {
                log.warn("关闭 MQTT 连接失败：{}", ex.getMessage());
            }
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    /** Paho 回调：处理成功才 ACK；处理失败保持未 ACK。 */
    private final class Callback implements MqttCallback {

        private final MqttClient mqttClient;

        private Callback(MqttClient mqttClient) {
            this.mqttClient = mqttClient;
        }

        @Override
        public void disconnected(MqttDisconnectResponse disconnectResponse) {
            log.warn("MQTT 断开：{}", disconnectResponse.getReasonString());
        }

        @Override
        public void mqttErrorOccurred(MqttException exception) {
            log.warn("MQTT 异常：{}", exception.getMessage());
        }

        @Override
        public void messageArrived(String topic, MqttMessage message) {
            try {
                handler.handle(topic, message.getPayload());
            } catch (RuntimeException ex) {
                // 不 ACK：保留在服务端会话中，重连后重投（TDengine 按 (pointId, ts) 幂等）
                log.error("处理上行消息失败，保留未 ACK：topic={} id={}", topic, message.getId(), ex);
                return;
            }
            try {
                mqttClient.messageArrivedComplete(message.getId(), message.getQos());
            } catch (MqttException ex) {
                log.warn("发送 PUBACK 失败：topic={} id={}，{}", topic, message.getId(), ex.getMessage());
            }
        }

        @Override
        public void deliveryComplete(IMqttToken token) {
            // QoS1 上行不需要处理
        }

        @Override
        public void connectComplete(boolean reconnect, String serverURI) {
            if (reconnect) {
                log.info("MQTT 重连成功：{}", serverURI);
            }
        }

        @Override
        public void authPacketArrived(int reasonCode, MqttProperties properties) {
            // 一期不使用 MQTT AUTH
        }
    }
}
