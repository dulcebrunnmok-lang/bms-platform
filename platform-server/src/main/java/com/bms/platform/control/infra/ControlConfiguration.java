package com.bms.platform.control.infra;

import com.bms.platform.control.app.CommandLock;
import com.bms.platform.control.app.CommandRateLimiter;
import com.bms.platform.control.app.ConfirmTokenStore;
import com.bms.platform.control.app.GatewayStatusLookup;
import com.bms.platform.control.app.MqttPublisher;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * M06 的装配：Redis 锁/限频/令牌/网关状态，以及 MQTT 指令发布。
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ControlProperties.class)
@EnableScheduling
public class ControlConfiguration {

    @Bean
    public CommandLock commandLock(StringRedisTemplate redis) {
        return new RedisCommandLock(redis);
    }

    @Bean
    public CommandRateLimiter commandRateLimiter(StringRedisTemplate redis) {
        return new RedisCommandRateLimiter(redis);
    }

    @Bean
    public ConfirmTokenStore confirmTokenStore(StringRedisTemplate redis, ObjectMapper objectMapper) {
        return new RedisConfirmTokenStore(redis, objectMapper);
    }

    @Bean
    public GatewayStatusLookup gatewayStatusLookup(StringRedisTemplate redis) {
        return new RedisGatewayStatusLookup(redis);
    }

    @Bean
    public MqttPublisher mqttPublisher(ControlProperties properties) {
        return new PahoMqttPublisher(properties);
    }
}
