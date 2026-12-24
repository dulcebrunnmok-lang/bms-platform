package com.bms.ingest.domain;

/**
 * 上行状态消息（mqtt-protocol.md 5）：{@code mid} 用于排查，{@code sentAt} 用于延迟统计。
 */
public record StatusMessage(String mid, long sentAt, GatewayStatus status) {
}
