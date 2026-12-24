package com.bms.platform.alarm.infra;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * 告警模块装配：配置属性（Mapper 由 mybatis-spring-boot 的 {@code @Mapper} 扫描注册）。
 */
@Configuration
@EnableConfigurationProperties(AlarmProperties.class)
public class AlarmConfiguration {
}
