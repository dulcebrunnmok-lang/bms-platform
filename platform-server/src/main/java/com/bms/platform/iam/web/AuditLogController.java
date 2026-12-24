package com.bms.platform.iam.web;

import com.bms.platform.iam.api.PermissionCodes;
import com.bms.platform.iam.app.AuditLogService;
import com.bms.platform.iam.app.ProjectAccessGuard;
import com.bms.platform.iam.web.dto.AuditLogResponse;
import com.bms.platform.shared.web.CursorSlice;
import java.time.Instant;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 审计日志查询（M01，游标分页）。
 */
@RestController
@RequestMapping("/api/v1/audit-logs")
public class AuditLogController {

    private final AuditLogService auditLogService;

    private final ProjectAccessGuard projectAccessGuard;

    private final IamWebMapper mapper;

    public AuditLogController(AuditLogService auditLogService, ProjectAccessGuard projectAccessGuard,
            IamWebMapper mapper) {
        this.auditLogService = auditLogService;
        this.projectAccessGuard = projectAccessGuard;
        this.mapper = mapper;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + PermissionCodes.AUDIT_READ + "')")
    public CursorSlice<AuditLogResponse> list(
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String actorId,
            @RequestParam(required = false) String action) {
        long projectId = projectAccessGuard.requireCurrentProject();
        CursorSlice<com.bms.platform.iam.app.view.AuditLogView> slice = auditLogService.list(projectId, cursor, size,
                from, to, IamIds.parseNullable(actorId, "actorId"), action);
        List<AuditLogResponse> items = slice.items().stream().map(mapper::toResponse).toList();
        return new CursorSlice<>(items, slice.nextCursor());
    }
}
