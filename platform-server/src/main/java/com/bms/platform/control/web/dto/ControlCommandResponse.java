package com.bms.platform.control.web.dto;

import java.time.Instant;

/**
 * 控制指令（contracts/openapi/control.yaml 的 ControlCommand）。
 */
public record ControlCommandResponse(
        String id,
        String pointId,
        String equipId,
        Object targetValue,
        String source,
        String requestedBy,
        String status,
        String rejectReason,
        Instant sentAt,
        Instant ackedAt,
        Double readbackValue,
        Instant expireAt,
        String traceId,
        String reason) {
}
