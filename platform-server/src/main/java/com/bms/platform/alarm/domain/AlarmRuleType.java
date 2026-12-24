package com.bms.platform.alarm.domain;

/**
 * 告警规则类型（domain-model 9.1）。
 */
public enum AlarmRuleType {
    /** 高于阈值。 */
    HIGH,
    /** 低于阈值。 */
    LOW,
    /** 状态值匹配。 */
    STATE,
    /** 通讯中断。 */
    COMM,
    /** 变化率超限。 */
    ROC
}
