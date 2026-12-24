package com.bms.platform.control.web.dto;

import java.time.Instant;
import java.util.List;

/**
 * 预校验结果（contracts/openapi/control.yaml 的 PrepareResult）。
 */
public record PrepareResponse(
        boolean allowed,
        String pointId,
        Object currentValue,
        Integer currentQuality,
        Object targetValue,
        String unit,
        String level,
        boolean requiresConfirm,
        boolean requiresReason,
        String confirmToken,
        Instant confirmExpiresAt,
        List<ValidationCheckResponse> checks) {
}
