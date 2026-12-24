package com.bms.platform.alarm.app.view;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 告警屏蔽视图（contracts/openapi/alarm.yaml 的 AlarmShelf）。
 */
public record AlarmShelfView(
        long id,
        long projectId,
        List<Long> pointIds,
        List<Long> equipIds,
        String reason,
        OffsetDateTime beginsAt,
        OffsetDateTime endsAt,
        Long createdBy,
        OffsetDateTime createdAt) {
}
