package com.bms.platform.control.domain;

import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.error.CommonErrorCode;
import java.util.Locale;

/**
 * 指令动作（mqtt-protocol.md 7.1）：WRITE 写值，RELEASE 释放平台控制。
 */
public enum CommandAction {

    WRITE,
    RELEASE;

    public static CommandAction parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return WRITE;
        }
        try {
            return valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BizException(CommonErrorCode.VALIDATION_FAILED, "不支持的指令动作：" + raw);
        }
    }
}
