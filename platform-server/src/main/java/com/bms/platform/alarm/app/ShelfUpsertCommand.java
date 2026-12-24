package com.bms.platform.alarm.app;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 创建告警屏蔽的命令（contracts/openapi/alarm.yaml 的 AlarmShelfUpsert）。
 */
public record ShelfUpsertCommand(
        List<Long> pointIds,
        List<Long> equipIds,
        String reason,
        OffsetDateTime beginsAt,
        OffsetDateTime endsAt) {
}
