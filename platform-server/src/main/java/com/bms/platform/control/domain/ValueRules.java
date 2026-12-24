package com.bms.platform.control.domain;

import java.util.List;
import java.util.Optional;

/**
 * 目标值校验（control-safety.md 第 4 节第 6 步）：类型、范围、步长、允许值。
 */
public final class ValueRules {

    /** 步长比较的浮点误差。 */
    private static final double EPSILON = 1e-9D;

    private ValueRules() {
    }

    /**
     * 校验目标值。
     *
     * @return 不合法原因；合法时为空
     */
    public static Optional<String> check(WritePolicy policy, String valueType, Object value) {
        if (value == null) {
            return Optional.of("目标值不能为空");
        }
        boolean digital = "DIGITAL".equalsIgnoreCase(valueType) || "ENUM".equalsIgnoreCase(valueType);
        Double numeric = toDouble(value);
        if (digital) {
            if (!(value instanceof Boolean) && numeric == null) {
                return Optional.of("目标值必须是开关量或枚举值");
            }
        } else if (numeric == null) {
            return Optional.of("目标值必须是数值");
        }
        if (policy.allowedValues() != null && !policy.allowedValues().isEmpty()
                && !containsAllowed(policy.allowedValues(), value)) {
            return Optional.of("目标值不在允许值清单中：" + value);
        }
        if (numeric == null) {
            return Optional.empty();
        }
        if (policy.min() != null && numeric < policy.min()) {
            return Optional.of("目标值 " + format(numeric) + " 低于允许下限 " + format(policy.min()));
        }
        if (policy.max() != null && numeric > policy.max()) {
            return Optional.of("目标值 " + format(numeric) + " 高于允许上限 " + format(policy.max()));
        }
        if (policy.step() != null && policy.step() > 0D) {
            double quotient = numeric / policy.step();
            if (Math.abs(quotient - Math.rint(quotient)) > EPSILON) {
                return Optional.of("目标值必须是步长 " + format(policy.step()) + " 的整数倍");
            }
        }
        return Optional.empty();
    }

    private static boolean containsAllowed(List<Object> allowedValues, Object value) {
        Double numeric = toDouble(value);
        Double targetNumber = value instanceof Boolean flag ? (flag ? 1D : 0D) : numeric;
        for (Object allowed : allowedValues) {
            if (allowed instanceof Boolean flag) {
                boolean targetBoolean = value instanceof Boolean target ? target
                        : (numeric != null && numeric != 0D);
                if (flag == targetBoolean) {
                    return true;
                }
                continue;
            }
            Double allowedNumber = toDouble(allowed);
            if (allowedNumber != null && targetNumber != null && Math.abs(allowedNumber - targetNumber) <= EPSILON) {
                return true;
            }
        }
        return false;
    }

    private static Double toDouble(Object value) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        if (value instanceof String text && !text.isBlank()) {
            try {
                return Double.valueOf(text.trim());
            } catch (NumberFormatException ex) {
                return null;
            }
        }
        return null;
    }

    private static String format(double value) {
        return value == Math.rint(value) ? Long.toString((long) value) : Double.toString(value);
    }
}
