package com.bms.platform.iam.app;

import com.bms.platform.iam.app.view.AuditLogView;
import com.bms.platform.iam.infra.entity.AuditLogEntity;
import com.bms.platform.iam.infra.mapper.AuditLogMapper;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.error.CommonErrorCode;
import com.bms.platform.shared.web.CursorSlice;
import com.bms.platform.shared.web.PageParams;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 审计日志查询（游标分页，api-design.md 1.1）。
 */
@Service
public class AuditLogService {

    private static final Logger log = LoggerFactory.getLogger(AuditLogService.class);

    private static final TypeReference<Map<String, Object>> DETAIL_TYPE = new TypeReference<>() {
    };

    private final AuditLogMapper auditLogMapper;

    private final ObjectMapper objectMapper;

    public AuditLogService(AuditLogMapper auditLogMapper, ObjectMapper objectMapper) {
        this.auditLogMapper = auditLogMapper;
        this.objectMapper = objectMapper;
    }

    /**
     * 游标分页查询：cursor 为上一页最后一条日志的 ID。
     */
    public CursorSlice<AuditLogView> list(long projectId, String cursor, Integer size, Instant from, Instant to,
            Long actorId, String action) {
        int limit = normalizeSize(size);
        Long cursorId = parseCursor(cursor);
        List<AuditLogEntity> rows = auditLogMapper.selectSlice(projectId, cursorId,
                toOffsetDateTime(from), toOffsetDateTime(to), actorId,
                action == null || action.isBlank() ? null : action.trim(), limit + 1);
        boolean hasMore = rows.size() > limit;
        List<AuditLogEntity> page = hasMore ? rows.subList(0, limit) : rows;
        String nextCursor = hasMore ? String.valueOf(page.get(page.size() - 1).getId()) : null;
        List<AuditLogView> items = page.stream().map(this::toView).toList();
        return new CursorSlice<>(items, nextCursor);
    }

    private static int normalizeSize(Integer size) {
        if (size == null) {
            return PageParams.DEFAULT_SIZE;
        }
        return Math.min(Math.max(size, 1), PageParams.MAX_SIZE);
    }

    private static Long parseCursor(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(cursor.trim());
        } catch (NumberFormatException ex) {
            throw new BizException(CommonErrorCode.VALIDATION_FAILED, "cursor 不是合法的游标");
        }
    }

    private AuditLogView toView(AuditLogEntity entity) {
        return new AuditLogView(entity.getId(), entity.getActorId(), entity.getAction(), entity.getTarget(),
                parseDetail(entity.getDetail()), entity.getIp(),
                entity.getAt() == null ? null : entity.getAt().toInstant());
    }

    private Map<String, Object> parseDetail(String detail) {
        if (detail == null || detail.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(detail, DETAIL_TYPE);
        } catch (JsonProcessingException ex) {
            log.warn("审计明细解析失败，按空明细返回", ex);
            return Map.of();
        }
    }

    private static OffsetDateTime toOffsetDateTime(Instant value) {
        return value == null ? null : value.atOffset(ZoneOffset.UTC);
    }
}
