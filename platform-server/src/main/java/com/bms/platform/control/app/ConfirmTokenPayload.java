package com.bms.platform.control.app;

import java.time.Instant;

/**
 * 二次确认令牌内容（control-safety.md 4.1）：与项目、用户、点位、动作和目标值绑定。
 */
public record ConfirmTokenPayload(
        long projectId,
        long userId,
        long pointId,
        String action,
        String valueJson,
        Instant expiresAt) {
}
