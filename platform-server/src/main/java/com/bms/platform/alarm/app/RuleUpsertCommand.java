package com.bms.platform.alarm.app;

import com.bms.platform.alarm.domain.AlarmRuleType;
import java.util.Map;

/**
 * 创建/修改告警规则的命令（contracts/openapi/alarm.yaml 的 AlarmRuleUpsert）。
 */
public record RuleUpsertCommand(
        String name,
        String scopeKind,
        Long pointId,
        Map<String, Object> selector,
        AlarmRuleType ruleType,
        Map<String, Object> params,
        int level,
        Long notifyPolicyId,
        boolean enabled,
        Integer version) {
}
