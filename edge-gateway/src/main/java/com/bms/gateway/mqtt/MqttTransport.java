package com.bms.gateway.mqtt;

/**
 * MQTT 传输抽象：生产实现为 Paho MQTT 5（TLS + 遗嘱 + QoS1），测试可替换为内存实现。
 */
public interface MqttTransport extends AutoCloseable {

    void connect(Listener listener);

    boolean isConnected();

    void publish(String topic, byte[] payload, boolean retain, PublishCallback callback);

    void subscribe(String topic, MessageConsumer consumer);

    void disconnect();

    @Override
    default void close() {
        disconnect();
    }

    interface Listener {

        void connected(boolean reconnect);

        void disconnected(Throwable cause);
    }

    interface PublishCallback {

        void completed();

        void failed(Throwable cause);
    }

    interface MessageConsumer {

        void accept(String topic, byte[] payload);
    }
}
