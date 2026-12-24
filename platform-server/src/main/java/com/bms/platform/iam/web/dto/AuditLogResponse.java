package com.bms.platform.iam.web.dto;

import java.time.Instant;
import java.util.Map;

/**
 * 审计日志响应体。
 */
public record AuditLogResponse(String id, String actorId, String action, String target,
        Map<String, Object> detail, String ip, Instant at) {
}
