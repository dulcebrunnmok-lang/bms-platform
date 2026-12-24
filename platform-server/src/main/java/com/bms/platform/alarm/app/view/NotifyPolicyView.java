package com.bms.platform.alarm.app.view;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/**
 * 通知策略视图（contracts/openapi/alarm.yaml 的 NotifyPolicy）。
 */
public record NotifyPolicyView(
        long id,
        long projectId,
        String name,
        List<Map<String, Object>> channels,
        Integer escalateAfterMinutes,
        boolean enabled,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {
}
