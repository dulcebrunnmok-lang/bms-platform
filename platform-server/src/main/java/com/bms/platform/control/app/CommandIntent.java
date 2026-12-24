package com.bms.platform.control.app;

import com.bms.platform.control.domain.CommandAction;
import com.bms.platform.control.domain.CommandSource;

/**
 * 控制意图（contracts/openapi/control.yaml 的 CommandIntent / CommandRequest）。
 *
 * @param pointId      点位 ID
 * @param value        目标值；RELEASE 时为 null
 * @param action       WRITE / RELEASE
 * @param source       指令来源
 * @param confirmToken 二次确认令牌（需要确认的点位必填）
 * @param reason       L3 级别必须填写的原因
 */
public record CommandIntent(long pointId, Object value, CommandAction action, CommandSource source,
        String confirmToken, String reason) {
}
