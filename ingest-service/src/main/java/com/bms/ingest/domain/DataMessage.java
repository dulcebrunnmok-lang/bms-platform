package com.bms.ingest.domain;

import java.util.List;

/**
 * 上行数据消息（mqtt-protocol.md 4）。
 *
 * @param mid      消息 ID（ULID）
 * @param sentAt   发送时间（Unix 毫秒），用于时钟偏差统计
 * @param cfgVer   生成数据时使用的网关配置版本
 * @param backfill 补传标记
 * @param points   读数列表，每条消息最多 1000 个点
 */
public record DataMessage(String mid, long sentAt, int cfgVer, boolean backfill, List<Reading> points) {
}
