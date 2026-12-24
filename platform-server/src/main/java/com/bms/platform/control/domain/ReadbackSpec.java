package com.bms.platform.control.domain;

/**
 * 回读确认参数（mqtt-protocol.md 7.1、control-safety.md 3）。
 *
 * @param delayMs   写入后等待多久回读
 * @param tolerance 回读值与目标值允许的偏差
 * @param timeoutMs 回读超时时间
 */
public record ReadbackSpec(long delayMs, double tolerance, long timeoutMs) {

    public static final ReadbackSpec DEFAULT = new ReadbackSpec(2000L, 0.1D, 10_000L);
}
