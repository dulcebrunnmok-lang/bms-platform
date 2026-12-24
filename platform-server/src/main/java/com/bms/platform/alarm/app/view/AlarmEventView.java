package com.bms.platform.alarm.app.view;

import com.bms.platform.alarm.domain.AlarmStatus;
import java.time.OffsetDateTime;

/**
 * 告警事件视图（contracts/openapi/alarm.yaml 的 AlarmEvent）。
 */
public record AlarmEventView(
        long id,
        long projectId,
        long ruleId,
        long pointId,
        Long equipId,
        Long spaceId,
        Long gatewayId,
        int level,
        AlarmStatus status,
        Double triggerValue,
        OffsetDateTime triggeredAt,
        OffsetDateTime clearedAt,
        OffsetDateTime ackedAt,
        Long ackedBy,
        OffsetDateTime closedAt,
        Long suppressedBy,
        int occurrenceCount,
        String source,
        String note,
        String ackNote,
        String ruleName,
        String pointName) {
}
