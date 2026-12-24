package com.bms.platform.realtime.web;

import com.bms.platform.shared.error.BizException;
import java.util.List;

/**
 * 路径/请求体中的雪花 ID 转换（contracts/openapi/common.yaml 的 Id：1~19 位数字字符串）。
 */
public final class RealtimeIds {

    private RealtimeIds() {
    }

    /** 批量解析；非法时返回 400。 */
    public static List<Long> parse(List<String> values, String field) {
        return values.stream().map(value -> require(value, field)).toList();
    }

    /** 解析单个 ID；非法时返回 400。 */
    public static long require(String value, String field) {
        if (value == null || value.isEmpty() || value.length() > 19) {
            throw BizException.invalidArgument(field + " 不是合法的点位 ID");
        }
        for (int index = 0; index < value.length(); index++) {
            if (!Character.isDigit(value.charAt(index))) {
                throw BizException.invalidArgument(field + " 不是合法的点位 ID");
            }
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException ex) {
            throw BizException.invalidArgument(field + " 不是合法的点位 ID");
        }
    }
}
