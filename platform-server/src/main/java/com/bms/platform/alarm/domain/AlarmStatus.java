package com.bms.platform.alarm.domain;

/**
 * 告警事件状态（domain-model 9.2）。
 *
 * <p>生命周期：{@code ACTIVE_UNACK} → {@code ACTIVE_ACK} → {@code CLEARED_UNACK} → {@code CLOSED}；
 * 恢复也可能直接发生在未确认时（{@code CLEARED_UNACK}）。
 */
public enum AlarmStatus {
    ACTIVE_UNACK,
    ACTIVE_ACK,
    CLEARED_UNACK,
    CLOSED;

    public boolean active() {
        return this == ACTIVE_UNACK || this == ACTIVE_ACK;
    }

    public boolean acked() {
        return this == ACTIVE_ACK || this == CLOSED;
    }
}
