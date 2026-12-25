package com.bms.platform.graphic.infra;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * 组态模块的基础设施装配。
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(GraphicProperties.class)
public class GraphicConfiguration {
}
