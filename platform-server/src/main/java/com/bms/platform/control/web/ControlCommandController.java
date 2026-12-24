package com.bms.platform.control.web;

import com.bms.platform.control.api.ControlPermissionCodes;
import com.bms.platform.control.app.ControlAccessGuard;
import com.bms.platform.control.app.ControlCommandService;
import com.bms.platform.control.app.view.CommandView;
import com.bms.platform.control.web.dto.CommandIntentRequest;
import com.bms.platform.control.web.dto.CommandRequest;
import com.bms.platform.control.web.dto.ControlCommandResponse;
import com.bms.platform.control.web.dto.PrepareResponse;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.web.IdempotencyKeyFilter;
import com.bms.platform.shared.web.PageParams;
import com.bms.platform.shared.web.PageResult;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 控制指令（M06，contracts/openapi/control.yaml）：
 * 预校验、正式下发、指令记录与详情。
 */
@RestController
@RequestMapping("/api/v1/control")
public class ControlCommandController {

    private static final int IDEMPOTENCY_KEY_MIN = 8;

    private static final int IDEMPOTENCY_KEY_MAX = 128;

    private final ControlAccessGuard accessGuard;

    private final ControlCommandService commandService;

    public ControlCommandController(ControlAccessGuard accessGuard, ControlCommandService commandService) {
        this.accessGuard = accessGuard;
        this.commandService = commandService;
    }

    @PostMapping("/commands:prepare")
    @PreAuthorize("hasAuthority('" + ControlPermissionCodes.COMMAND_EXECUTE + "')")
    public PrepareResponse prepare(@Valid @RequestBody CommandIntentRequest request) {
        long projectId = accessGuard.requireProject();
        long userId = accessGuard.currentUserId();
        return ControlWebMapper.toResponse(commandService.prepare(projectId, userId,
                ControlWebMapper.toIntent(request)));
    }

    @PostMapping("/commands")
    @PreAuthorize("hasAuthority('" + ControlPermissionCodes.COMMAND_EXECUTE + "')")
    public ResponseEntity<ControlCommandResponse> create(
            @RequestHeader(value = IdempotencyKeyFilter.HEADER, required = false) String idempotencyKey,
            @Valid @RequestBody CommandRequest request) {
        requireIdempotencyKey(idempotencyKey);
        long projectId = accessGuard.requireProject();
        long userId = accessGuard.currentUserId();
        CommandView view = commandService.execute(projectId, userId, ControlWebMapper.toIntent(request));
        return ResponseEntity.status(HttpStatus.CREATED).body(ControlWebMapper.toResponse(view));
    }

    @GetMapping("/commands")
    @PreAuthorize("hasAuthority('" + ControlPermissionCodes.COMMAND_READ + "')")
    public PageResult<ControlCommandResponse> list(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String pointId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        long projectId = accessGuard.requireProject();
        PageResult<CommandView> result = commandService.list(projectId, PageParams.of(page, size, sort),
                ControlIds.parseNullable(pointId, "pointId"), status, from, to);
        List<ControlCommandResponse> items = result.items().stream().map(ControlWebMapper::toResponse).toList();
        return new PageResult<>(items, result.total(), result.page(), result.size());
    }

    @GetMapping("/commands/{id}")
    @PreAuthorize("hasAuthority('" + ControlPermissionCodes.COMMAND_READ + "')")
    public ControlCommandResponse get(@PathVariable String id) {
        long projectId = accessGuard.requireProject();
        return ControlWebMapper.toResponse(commandService.getCommand(projectId, ControlIds.require(id, "id")));
    }

    private static void requireIdempotencyKey(String key) {
        if (key == null || key.isBlank()) {
            throw BizException.invalidArgument("控制接口必须携带 Idempotency-Key 请求头");
        }
        int length = key.trim().length();
        if (length < IDEMPOTENCY_KEY_MIN || length > IDEMPOTENCY_KEY_MAX) {
            throw BizException.invalidArgument("Idempotency-Key 长度必须在 " + IDEMPOTENCY_KEY_MIN + "~"
                    + IDEMPOTENCY_KEY_MAX + " 之间");
        }
    }
}
