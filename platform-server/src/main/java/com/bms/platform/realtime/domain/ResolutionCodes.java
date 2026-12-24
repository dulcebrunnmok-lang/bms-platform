package com.bms.platform.realtime.domain;

import com.bms.platform.timeseries.api.Resolution;

/**
 * 精度与接口字面量的互转（contracts/openapi/realtime.yaml：{@code AUTO / RAW / 1m / 15m / 1h / 1d}）。
 */
public final class ResolutionCodes {

    private ResolutionCodes() {
    }

    /** 响应中的精度字面量（不含 AUTO）。 */
    public static String code(Resolution resolution) {
        return switch (resolution) {
            case RAW -> "RAW";
            case MINUTE_1 -> "1m";
            case MINUTE_15 -> "15m";
            case HOUR_1 -> "1h";
            case DAY_1 -> "1d";
        };
    }

    /**
     * 解析请求中的精度。
     *
     * @return {@code null} 表示 AUTO
     * @throws IllegalArgumentException 未知精度
     */
    public static Resolution parse(String code) {
        if (code == null || code.isBlank() || "AUTO".equalsIgnoreCase(code.trim())) {
            return null;
        }
        return switch (code.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "raw" -> Resolution.RAW;
            case "1m" -> Resolution.MINUTE_1;
            case "15m" -> Resolution.MINUTE_15;
            case "1h" -> Resolution.HOUR_1;
            case "1d" -> Resolution.DAY_1;
            default -> throw new IllegalArgumentException("不支持的精度：" + code);
        };
    }
}
