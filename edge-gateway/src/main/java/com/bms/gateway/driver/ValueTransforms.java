package com.bms.gateway.driver;

import java.util.Map;

/**
 * 原始值到工程量的换算（contracts/schemas/point.transform.schema.json，在网关端执行）。
 */
public final class ValueTransforms {

    private ValueTransforms() {
    }

    /** 应用换算；未配置或非数值时原样返回。 */
    public static Object apply(Object raw, Map<String, Object> transform) {
        if (transform == null || transform.isEmpty() || !(raw instanceof Number number)) {
            return raw;
        }
        Object type = transform.get("type");
        if (!(type instanceof String name)) {
            return raw;
        }
        double value = number.doubleValue();
        return switch (name) {
            case "LINEAR" -> value * number(transform, "factor", 1.0) + number(transform, "offset", 0.0);
            case "RANGE" -> range(value, transform);
            default -> raw;
        };
    }

    private static double range(double raw, Map<String, Object> transform) {
        double rawMin = number(transform, "rawMin", 0.0);
        double rawMax = number(transform, "rawMax", 0.0);
        double engMin = number(transform, "engMin", 0.0);
        double engMax = number(transform, "engMax", 0.0);
        if (rawMax == rawMin) {
            return raw;
        }
        double ratio = (raw - rawMin) / (rawMax - rawMin);
        if (!Boolean.FALSE.equals(transform.get("clamp"))) {
            ratio = Math.max(0.0, Math.min(1.0, ratio));
        }
        return engMin + ratio * (engMax - engMin);
    }

    private static double number(Map<String, Object> map, String key, double fallback) {
        Object value = map.get(key);
        return value instanceof Number number ? number.doubleValue() : fallback;
    }
}
