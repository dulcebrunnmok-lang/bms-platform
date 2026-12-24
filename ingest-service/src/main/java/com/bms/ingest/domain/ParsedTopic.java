package com.bms.ingest.domain;

/**
 * 解析后的上行主题 {@code {p}/{gw}/{kind}}（mqtt-protocol.md 第 2 节）。
 *
 * <p>{@code projectCode} 与 {@code gatewayCode} 来自主题，必须与消息内容和网关配置交叉校验。
 */
public record ParsedTopic(String projectCode, String gatewayCode, MessageKind kind) {
}
