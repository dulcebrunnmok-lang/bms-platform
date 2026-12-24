package com.bms.gateway.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 下行指令（mqtt-protocol.md 7.1）。
 *
 * @param cmdId    平台指令 ID，用于去重
 * @param pointId  点位 ID
 * @param action   {@code WRITE} / {@code RELEASE}
 * @param value    目标值；RELEASE 时为空
 * @param priority BACnet 写优先级（1~7 由网关硬编码拒绝）
 * @param expireAt 指令过期时间（Unix 毫秒），过期拒绝执行
 * @param readback 回读确认参数
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CmdCommand(Long cmdId, Long pointId, String action, Object value, Integer priority, Long expireAt,
        Readback readback) {

    /** 回读参数；缺省值与 control-safety.md 第 3 节一致。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Readback(long delayMs, double tolerance, long timeoutMs) {

        public static final Readback DEFAULT = new Readback(2000L, 0.1D, 10_000L);

        public Readback {
            delayMs = Math.max(0L, delayMs);
            timeoutMs = timeoutMs <= 0L ? DEFAULT.timeoutMs() : timeoutMs;
        }

        public static Readback orDefault(Readback readback) {
            return readback == null ? DEFAULT : readback;
        }
    }
}
