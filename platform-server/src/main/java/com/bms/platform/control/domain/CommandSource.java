package com.bms.platform.control.domain;

import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.error.CommonErrorCode;
import java.util.Locale;

/**
 * 指令来源（api-design.md M06、contracts/openapi/control.yaml）。
 *
 * <p>一期 AI 只产生建议，不允许直接下发（control-safety.md 8.2），
 * 即使写策略的 allowedSources 中包含 AI，也会在校验第 3 步被拒绝。
 */
public enum CommandSource {

    UI,
    SCHEDULE,
    SCENE,
    RULE,
    AI,
    API;

    /** 解析请求中的来源；空值默认 UI。 */
    public static CommandSource parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return UI;
        }
        try {
            return valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BizException(CommonErrorCode.VALIDATION_FAILED, "不支持的指令来源：" + raw);
        }
    }
}
