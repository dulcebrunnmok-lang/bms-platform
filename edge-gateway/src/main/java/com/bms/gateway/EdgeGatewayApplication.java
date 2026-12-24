package com.bms.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 采集网关入口（M03）：协议驱动、断线缓存与补传、指令执行与回读、配置热更新。
 *
 * <p>网关不提供 Web 端口；与平台的交互只有 MQTT（上行数据/状态/回执）与被动的 mTLS 配置拉取。
 */
@SpringBootApplication
public class EdgeGatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(EdgeGatewayApplication.class, args);
    }
}
