package com.bms.ingest.domain;

/**
 * 通道状态（mqtt-protocol.md 5.2 的 {@code channels} 数组项）。
 *
 * @param pollCycleMs 一轮轮询的实际耗时，明显大于配置周期说明通道过载
 */
public record ChannelStatus(long id, String state, Integer devOk, Integer devFail, Integer pollCycleMs) {
}
