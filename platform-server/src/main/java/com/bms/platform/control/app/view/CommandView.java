package com.bms.platform.control.app.view;

import java.time.Instant;

/**
 * 控制指令展示对象（contracts/openapi/control.yaml 的 ControlCommand）。
 */
public record CommandView(
        long id,
        long pointId,
        Long equipId,
        Object targetValue,
        String source,
        long requestedBy,
        String status,
        String rejectReason,
        Instant sentAt,
        Instant ackedAt,
        Double readbackValue,
        Instant expireAt,
        String traceId,
        String reason) {
}
