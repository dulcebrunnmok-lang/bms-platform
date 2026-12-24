package com.bms.platform.control.app.view;

import com.bms.platform.control.domain.ValidationCheck;
import java.time.Instant;
import java.util.List;

/**
 * 预校验结果（contracts/openapi/control.yaml 的 PrepareResult）。
 */
public record PrepareView(
        boolean allowed,
        long pointId,
        Object currentValue,
        Integer currentQuality,
        Object targetValue,
        String unit,
        String level,
        boolean requiresConfirm,
        boolean requiresReason,
        String confirmToken,
        Instant confirmExpiresAt,
        List<ValidationCheck> checks) {
}
