package com.bms.platform.iam.app.view;

import java.time.Instant;
import java.util.Map;

/**
 * 审计日志视图。
 */
public record AuditLogView(long id, Long actorId, String action, String target, Map<String, Object> detail,
        String ip, Instant at) {
}
