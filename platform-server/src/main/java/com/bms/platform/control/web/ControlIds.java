package com.bms.platform.control.web;

import com.bms.platform.shared.error.BizException;

/**
 * 路径/请求体中的 ID 解析：ID 一律以字符串传输（api-design.md 1）。
 */
final class ControlIds {

    private ControlIds() {
    }

    static long require(String raw, String field) {
        if (raw == null || raw.isBlank()) {
            throw BizException.invalidArgument(field + " 不能为空");
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException ex) {
            throw BizException.invalidArgument(field + " 必须是数字 ID");
        }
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
}
