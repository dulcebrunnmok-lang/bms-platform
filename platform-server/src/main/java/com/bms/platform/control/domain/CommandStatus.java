package com.bms.platform.control.domain;

/**
 * 指令状态机（control-safety.md 第 5 节）。
 *
 * <pre>
 * PENDING -> REJECTED / SENT
 * SENT    -> SUCCESS / FAILED / TIMEOUT
 * </pre>
 *
 * <p>TIMEOUT 表示执行结果未知，不表示没有执行。
 */
public enum CommandStatus {

    PENDING,
    REJECTED,
    SENT,
    SUCCESS,
    FAILED,
    TIMEOUT;

    /** 是否终态（终态才释放分布式锁）。 */
    public boolean terminal() {
        return this == REJECTED || this == SUCCESS || this == FAILED || this == TIMEOUT;
    }

    /** 是否等待回执（含已下发但尚未收到最终回执）。 */
    public boolean awaitingResult() {
        return this == PENDING || this == SENT;
    }
}
