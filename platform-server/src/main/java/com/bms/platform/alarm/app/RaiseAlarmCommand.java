package com.bms.platform.alarm.app;

/**
 * 产生一条告警事件所需的字段。
 *
 * @param ruleId       规则 ID；{@code 0} 表示平台内置告警（如网关离线）
 * @param suppressedBy 被哪条父告警抑制；无抑制时为空
 */
public record RaiseAlarmCommand(
        long projectId,
        long ruleId,
        long pointId,
        Long equipId,
        Long spaceId,
        Long gatewayId,
        int level,
        String ruleName,
        String pointName,
        Double triggerValue,
        String source,
        Long suppressedBy,
        String note) {
}
