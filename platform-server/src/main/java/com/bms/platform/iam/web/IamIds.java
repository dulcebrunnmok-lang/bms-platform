package com.bms.platform.iam.web;

import com.bms.platform.shared.error.BizException;
import java.util.List;

/**
 * 路径/请求体中的 ID 解析：ID 一律以字符串传输（api-design.md 1）。
 */
final class IamIds {

    private IamIds() {
    }

    static long require(String raw, String field) {
        Long parsed = parseNullable(raw, field);
        if (parsed == null) {
            throw BizException.invalidArgument(field + " 不能为空");
        }
        return parsed;
    }

    static Long parseNullable(String raw, String field) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException ex) {
            throw BizException.invalidArgument(field + " 必须是数字 ID");
        }
    }

    static List<Long> parseList(List<String> rawValues, String field) {
        if (rawValues == null) {
            return List.of();
        }
        return rawValues.stream().map(value -> require(value, field)).toList();
    }
}
