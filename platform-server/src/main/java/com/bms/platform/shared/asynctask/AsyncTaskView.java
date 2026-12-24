package com.bms.platform.shared.asynctask;

import java.time.OffsetDateTime;
import java.util.Map;

/**
 * 异步任务视图（对应 contracts/openapi/common.yaml 的 TaskStatus）。
 */
public record AsyncTaskView(
        long taskId,
        String type,
        AsyncTaskStatus status,
        Double progress,
        Map<String, Object> result,
        String error,
        OffsetDateTime createdAt,
        OffsetDateTime finishedAt) {
}
