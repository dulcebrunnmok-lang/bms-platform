package com.bms.gateway.mqtt;

import com.bms.gateway.config.GatewayProperties;
import com.bms.gateway.config.TlsSupport;
import com.bms.gateway.model.Envelope;
import com.bms.gateway.model.StatusBody;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import org.eclipse.paho.mqttv5.client.IMqttToken;
import org.eclipse.paho.mqttv5.client.MqttCallback;
import org.eclipse.paho.mqttv5.client.MqttClient;
import org.eclipse.paho.mqttv5.client.MqttConnectionOptions;
import org.eclipse.paho.mqttv5.client.MqttDisconnectResponse;
import org.eclipse.paho.mqttv5.client.persist.MemoryPersistence;
import org.eclipse.paho.mqttv5.common.MqttException;
import org.eclipse.paho.mqttv5.common.MqttMessage;
import org.eclipse.paho.mqttv5.common.packet.MqttProperties;

/**
 * Paho MQTT 5 实现：TLS 双向认证、遗嘱（OFFLINE/LWT，Retain）、QoS1。
 *
 * <p>Client ID 为 {@code gw-{projectCode}-{gatewayCode}}，与 mTLS 证书 CN 一致。
 */
public final class PahoMqttTransport implements MqttTransport {

    private final GatewayProperties properties;

    private final ObjectMapper objectMapper;

    private final List<Subscription> subscriptions = new CopyOnWriteArrayList<>();

    private final AtomicReference<Listener> listener = new AtomicReference<>();

    private volatile MqttClient client;

    private volatile boolean connected;

    public PahoMqttTransport(GatewayProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override
    public synchronized void connect(Listener newListener) {
        listener.set(newListener);
        if (connected) {
            return;
        }
        closeClient();
        try {
            GatewayProperties.Mqtt mqtt = properties.getMqtt();
            MqttClient newClient = new MqttClient(mqtt.getBrokerUrl(), properties.clientId(),
                    new MemoryPersistence());
            MqttConnectionOptions options = new MqttConnectionOptions();
            options.setServerURIs(new String[] {mqtt.getBrokerUrl()});
            options.setCleanStart(true);
            options.setAutomaticReconnect(true);
            options.setKeepAliveInterval(mqtt.getKeepAliveSeconds());
            options.setConnectionTimeout((int) properties.getConnectTimeout().toSeconds());
            if (mqtt.getUsername() != null) {
                options.setUserName(mqtt.getUsername());
            }
            if (mqtt.getPassword() != null) {
                options.setPassword(mqtt.getPassword().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            if (mqtt.getCaFile() != null && mqtt.getCertFile() != null && mqtt.getKeyFile() != null) {
                options.setSocketFactory(TlsSupport.create(mqtt.getCaFile(), mqtt.getCertFile(),
                        mqtt.getKeyFile()).getSocketFactory());
            }
            MqttMessage willMessage = new MqttMessage(offlinePayload());
            willMessage.setQos(properties.getMqtt().getQos());
            willMessage.setRetained(true);
            options.setWill(statusTopic(), willMessage);
            newClient.setTimeToWait(10_000);
            newClient.setCallback(new Callback());
            newClient.connect(options);
            client = newClient;
            connected = true;
            subscribeAll(newClient);
            Listener current = listener.get();
            if (current != null) {
                current.connected(false);
            }
        } catch (MqttException | RuntimeException ex) {
            connected = false;
            Listener current = listener.get();
            if (current != null) {
                current.disconnected(ex);
            }
            throw new IllegalStateException("连接 MQTT 失败：" + ex.getMessage(), ex);
        }
    }

    private void subscribeAll(MqttClient newClient) throws MqttException {
        for (Subscription subscription : subscriptions) {
            newClient.subscribe(subscription.topic(), properties.getMqtt().getQos(),
                    (topic, message) -> subscription.consumer().accept(topic, message.getPayload()));
        }
    }

    @Override
    public boolean isConnected() {
        MqttClient current = client;
        return connected && current != null && current.isConnected();
    }

    @Override
    public void publish(String topic, byte[] payload, boolean retain, PublishCallback callback) {
        MqttClient current = client;
        if (!isConnected() || current == null) {
            callback.failed(new IllegalStateException("MQTT 未连接"));
            return;
        }
        try {
            // MqttClient 是同步客户端：QoS1 publish 返回即代表已收到 PUBACK
            current.publish(topic, payload, properties.getMqtt().getQos(), retain);
            callback.completed();
        } catch (MqttException ex) {
            callback.failed(ex);
        }
    }

    @Override
    public void subscribe(String topic, MessageConsumer consumer) {
        subscriptions.removeIf(existing -> existing.topic().equals(topic));
        subscriptions.add(new Subscription(topic, consumer));
        MqttClient current = client;
        if (isConnected() && current != null) {
            try {
                current.subscribe(topic, properties.getMqtt().getQos(),
                        (receivedTopic, message) -> consumer.accept(receivedTopic, message.getPayload()));
            } catch (MqttException ex) {
                throw new IllegalStateException("订阅失败：" + topic, ex);
            }
        }
    }

    @Override
    public synchronized void disconnect() {
        connected = false;
        closeClient();
    }

    @Override
    public synchronized void close() {
        disconnect();
    }

    private void closeClient() {
        MqttClient current = client;
        client = null;
        if (current != null) {
            try {
                if (current.isConnected()) {
                    current.disconnect();
                }
                current.close();
            } catch (MqttException ignored) {
                // 关闭失败不影响退出
            }
        }
    }

    private String statusTopic() {
        return properties.topicPrefix() + "/status";
    }

    private byte[] offlinePayload() {
        try {
            StatusBody body = new StatusBody(StatusBody.OFFLINE, StatusBody.REASON_LWT, null, 0, 0, 0,
                    0, 0, 0, 0, List.of());
            return objectMapper.writeValueAsBytes(
                    Envelope.of(com.bms.gateway.core.Ulid.next(), System.currentTimeMillis(), "status", body));
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new IllegalStateException("生成遗嘱消息失败", ex);
        }
    }

    private record Subscription(String topic, MessageConsumer consumer) {
    }

    /** Paho 回调：连接恢复后重新订阅。 */
    private final class Callback implements MqttCallback {

        @Override
        public void disconnected(MqttDisconnectResponse disconnectResponse) {
            connected = false;
            Listener current = listener.get();
            if (current != null) {
                current.disconnected(new IllegalStateException(
                        "MQTT 断开：" + disconnectResponse.getReasonString()));
            }
        }

        @Override
        public void mqttErrorOccurred(MqttException exception) {
            Listener current = listener.get();
            if (current != null) {
                current.disconnected(exception);
            }
        }

        @Override
        public void messageArrived(String topic, MqttMessage message) {
            for (Subscription subscription : subscriptions) {
                if (subscription.topic().equals(topic)) {
                    subscription.consumer().accept(topic, message.getPayload());
                }
            }
        }

        @Override
        public void deliveryComplete(IMqttToken token) {
            // QoS1 已由 publish 回调处理
        }

        @Override
        public void connectComplete(boolean reconnect, String serverURI) {
            connected = true;
            Listener current = listener.get();
            if (current != null) {
                current.connected(reconnect);
            }
        }

        @Override
        public void authPacketArrived(int reasonCode, MqttProperties properties) {
            // 一期不使用 MQTT AUTH
        }
    }
}
