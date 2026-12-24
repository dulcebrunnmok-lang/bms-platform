package com.bms.platform.alarm.domain;

/**
 * 条件判定结果：告警、恢复、保持（死区内或数据质量不可用）。
 */
public enum ConditionResult {
    ALARM,
    CLEAR,
    HOLD
}
