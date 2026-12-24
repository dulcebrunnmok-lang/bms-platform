package com.bms.platform.alarm.app.view;

import com.bms.platform.alarm.domain.AlarmRuleType;
import java.time.OffsetDateTime;
import java.util.Map;

/**
 * 告警规则视图（contracts/openapi/alarm.yaml 的 AlarmRule）。
 *
 * @param matchedPointCount 选择器当前匹配到的点位数（POINT 规则为 1）
 */
public record AlarmRuleView(
        long id,
        long projectId,
        String name,
        String scopeKind,
        Long pointId,
        Map<String, Object> selector,
        AlarmRuleType ruleType,
        Map<String, Object> params,
        int level,
        Long notifyPolicyId,
        boolean enabled,
        int matchedPointCount,
        int version,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {
}
