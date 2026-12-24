package com.bms.platform.realtime.domain;

/**
 * 实时快照（domain-model 第 11 节）：Redis 键 {@code rt:pt:{pointId}} 的内容。
 *
 * @param value   值；通讯失败时为空
 * @param tsMillis 设备侧采样时间（Unix 毫秒）
 * @param quality 质量码位掩码
 * @param rtsMillis 平台接收时间（Unix 毫秒）
 */
public record Snapshot(long pointId, Double value, long tsMillis, int quality, long rtsMillis) {
}
