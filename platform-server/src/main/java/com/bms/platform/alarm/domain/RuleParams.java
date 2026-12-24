package com.bms.platform.alarm.domain;

import java.util.Map;

/**
 * 告警规则参数（contracts/schemas/alarm_rule.params.schema.json）。
 *
 * <p>解析时按规则类型校验必填阈值，避免运行期出现“规则永远不触发”的静默错误。
 *
 * @param deadband    死区：越过阈值后需回落到阈值 ± 死区之外才恢复
 * @param durationS   持续时间：条件需连续满足的秒数，0 表示立即
 */
public record RuleParams(
        Double high,
        Double low,
        Object stateValue,
        Double rocThreshold,
        Integer rocWindowS,
        Integer commTimeoutS,
        double deadband,
        int durationS) {

    public static final int DEFAULT_COMM_TIMEOUT_S = 90;

    /** 解析并校验参数；参数非法时抛出 {@link IllegalArgumentException}（由 web 层转为 422）。 */
    public static RuleParams parse(AlarmRuleType type, Map<String, Object> raw) {
        Map<String, Object> params = raw == null ? Map.of() : raw;
        Double high = number(params.get("high"), "high");
        Double low = number(params.get("low"), "low");
        Object stateValue = params.get("stateValue");
        Double rocThreshold = number(params.get("rocThreshold"), "rocThreshold");
        Integer rocWindowS = integer(params.get("rocWindowS"), "rocWindowS");
        Integer commTimeoutS = integer(params.get("commTimeoutS"), "commTimeoutS");
        double deadband = number(params.get("deadband"), "deadband") == null
                ? 0d : number(params.get("deadband"), "deadband");
        int durationS = integer(params.get("durationS"), "durationS") == null
                ? 0 : integer(params.get("durationS"), "durationS");
        if (deadband < 0) {
            throw new IllegalArgumentException("deadband 不能为负数");
        }
        if (durationS < 0) {
            throw new IllegalArgumentException("durationS 不能为负数");
        }
        switch (type) {
            case HIGH -> require(high, "HIGH 规则需要 high");
            case LOW -> require(low, "LOW 规则需要 low");
            case STATE -> require(stateValue, "STATE 规则需要 stateValue");
            case ROC -> {
                require(rocThreshold, "ROC 规则需要 rocThreshold");
                if (rocWindowS == null || rocWindowS < 1) {
                    throw new IllegalArgumentException("ROC 规则需要 rocWindowS（至少 1 秒）");
                }
            }
            case COMM -> {
                if (commTimeoutS != null && commTimeoutS < 1) {
                    throw new IllegalArgumentException("commTimeoutS 至少 1 秒");
                }
            }
        }
        return new RuleParams(high, low, stateValue, rocThreshold, rocWindowS, commTimeoutS,
                deadband, durationS);
    }

    public int commTimeoutOrDefault() {
        return commTimeoutS == null ? DEFAULT_COMM_TIMEOUT_S : commTimeoutS;
    }

    private static void require(Object value, String message) {
        if (value == null) {
            throw new IllegalArgumentException(message);
        }
    }

    private static Double number(Object raw, String field) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof Number number) {
            return number.doubleValue();
        }
        try {
            return Double.valueOf(String.valueOf(raw));
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(field + " 必须是数字");
        }
    }

    private static Integer integer(Object raw, String field) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.valueOf(String.valueOf(raw));
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(field + " 必须是整数");
        }
    }
}
