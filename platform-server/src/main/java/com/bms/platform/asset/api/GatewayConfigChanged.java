package com.bms.platform.asset.api;

/**
 * 网关配置版本变化事件（dev-conventions 3.3：事件用过去式命名）。
 *
 * <p>由 M02 在配置变更事务提交后发布；MQTT 配置下发执行器（T21）监听后投递发件箱，
 * 发布到 {@code {项目编码}/{网关编码}/config}（Retain）。
 *
 * @param projectId     项目 ID
 * @param gatewayId     网关 ID
 * @param gatewayCode   网关编码（MQTT Client ID 与主题中的 {gw}）
 * @param configVersion 新的配置版本
 * @param topic         下行通知主题
 */
public record GatewayConfigChanged(
        long projectId,
        long gatewayId,
        String gatewayCode,
        long configVersion,
        String topic) {
}
