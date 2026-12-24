package com.bms.platform.control.app;

/**
 * MQTT 指令发布（dev-conventions 2.1-5：只有 control 模块可以发布指令主题）。
 */
public interface MqttPublisher {

    /**
     * 发布消息（QoS 1）。
     *
     * @param topic   MQTT 主题，形如 {@code {projectCode}/{gatewayCode}/cmd}
     * @param payload 消息 JSON
     * @throws RuntimeException 发布失败（Broker 不可达等）
     */
    void publish(String topic, String payload);
}
