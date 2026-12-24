package com.bms.platform.alarm.domain;

/**
 * 单点条件判定（不含持续时间与告警生命周期，由引擎维护）。
 *
 * <p>数据质量不可用时返回 {@link ConditionResult#HOLD}：阈值规则不因断线而产生误报或误恢复，
 * 通讯类问题由 COMM 规则负责。
 */
public final class RuleCondition {

    /** STALE | COMM_FAIL | OUT_OF_RANGE | DEVICE_FAULT | CONFIG_ERROR。 */
    public static final int VALUE_UNUSABLE_MASK = 0x0001 | 0x0002 | 0x0004 | 0x0040 | 0x0100;

    /** 通讯失败相关位：STALE | COMM_FAIL | CONFIG_ERROR。 */
    public static final int COMM_FAILED_MASK = 0x0001 | 0x0002 | 0x0100;

    private RuleCondition() {
    }

    public static boolean valueUsable(int quality) {
        return (quality & VALUE_UNUSABLE_MASK) == 0;
    }

    public static boolean commFailed(int quality) {
        return (quality & COMM_FAILED_MASK) != 0;
    }

    /**
     * @param type     规则类型
     * @param params   参数
     * @param value    当前值
     * @param quality  质量码
     * @param lastValue 上一样本值（ROC 用；其它类型忽略）
     * @param lastTsMillis 上一样本时间（ROC 用；其它类型忽略）
     * @param nowMillis 当前时间
     */
    public static ConditionResult evaluate(AlarmRuleType type, RuleParams params, Double value, int quality,
            Double lastValue, Long lastTsMillis, long nowMillis) {
        if (type == AlarmRuleType.COMM) {
            return commFailed(quality) ? ConditionResult.ALARM : ConditionResult.CLEAR;
        }
        if (value == null || !valueUsable(quality)) {
            return ConditionResult.HOLD;
        }
        return switch (type) {
            case HIGH -> high(params, value);
            case LOW -> low(params, value);
            case STATE -> state(params, value);
            case ROC -> roc(params, value, lastValue, lastTsMillis, nowMillis);
            case COMM -> ConditionResult.HOLD;
        };
    }

    private static ConditionResult high(RuleParams params, double value) {
        double high = params.high();
        if (value > high) {
            return ConditionResult.ALARM;
        }
        return value < high - params.deadband() ? ConditionResult.CLEAR : ConditionResult.HOLD;
    }

    private static ConditionResult low(RuleParams params, double value) {
        double low = params.low();
        if (value < low) {
            return ConditionResult.ALARM;
        }
        return value > low + params.deadband() ? ConditionResult.CLEAR : ConditionResult.HOLD;
    }

    private static ConditionResult state(RuleParams params, double value) {
        return equalsState(params.stateValue(), value) ? ConditionResult.ALARM : ConditionResult.CLEAR;
    }

    private static ConditionResult roc(RuleParams params, double value, Double lastValue, Long lastTsMillis,
            long nowMillis) {
        if (lastValue == null || lastTsMillis == null) {
            return ConditionResult.HOLD;
        }
        long elapsedMillis = nowMillis - lastTsMillis;
        if (elapsedMillis <= 0) {
            return ConditionResult.HOLD;
        }
        double windowS = params.rocWindowS();
        if (elapsedMillis > windowS * 1000d) {
            return ConditionResult.HOLD;
        }
        double rate = Math.abs(value - lastValue) / (elapsedMillis / 1000d);
        return rate >= params.rocThreshold() ? ConditionResult.ALARM : ConditionResult.CLEAR;
    }

    private static boolean equalsState(Object expected, double value) {
        if (expected instanceof Boolean bool) {
            return value != 0d == bool;
        }
        if (expected instanceof Number number) {
            return number.doubleValue() == value;
        }
        return expected != null && String.valueOf(expected).equals(String.valueOf(value));
    }
}
