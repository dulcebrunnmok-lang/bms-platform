package com.bms.gateway.config;

import com.bms.gateway.backfill.BackfillStore;
import com.bms.gateway.core.ConfigClient;
import com.bms.gateway.core.GatewayAgent;
import com.bms.gateway.driver.DriverFactory;
import com.bms.gateway.driver.DriverRegistry;
import com.bms.gateway.driver.bacnet.BacnetDriverFactory;
import com.bms.gateway.driver.modbus.ModbusTcpDriverFactory;
import com.bms.gateway.mqtt.MqttTransport;
import com.bms.gateway.mqtt.PahoMqttTransport;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.util.List;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 网关装配：MQTT 传输、配置拉取、断线缓存与运行时。
 */
@Configuration
@EnableConfigurationProperties(GatewayProperties.class)
public class GatewayConfiguration {

    @Bean
    public ObjectMapper objectMapper() {
        return new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    }

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    public DriverFactory bacnetDriverFactory() {
        return new BacnetDriverFactory();
    }

    @Bean
    public DriverFactory modbusTcpDriverFactory() {
        return new ModbusTcpDriverFactory();
    }

    @Bean
    public DriverRegistry driverRegistry(List<DriverFactory> factories) {
        return new DriverRegistry(factories);
    }

    @Bean
    public BackfillStore backfillStore(GatewayProperties properties) {
        return new BackfillStore(properties.getDataDir());
    }

    @Bean
    public ConfigClient configClient(GatewayProperties properties, ObjectMapper objectMapper) {
        return new ConfigClient(properties, objectMapper);
    }

    @Bean
    public MqttTransport mqttTransport(GatewayProperties properties, ObjectMapper objectMapper) {
        return new PahoMqttTransport(properties, objectMapper);
    }

    @Bean(initMethod = "start", destroyMethod = "stop")
    public GatewayAgent gatewayAgent(GatewayProperties properties, MqttTransport mqttTransport,
            ConfigClient configClient, DriverRegistry driverRegistry, BackfillStore backfillStore,
            ObjectMapper objectMapper, Clock clock) {
        return new GatewayAgent(properties, mqttTransport, configClient, driverRegistry, backfillStore,
                objectMapper, clock);
    }
}
