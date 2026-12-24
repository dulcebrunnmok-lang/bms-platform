package com.bms.platform.alarm.web;

import com.bms.platform.alarm.api.AlarmPermissionCodes;
import com.bms.platform.alarm.app.AlarmAccessGuard;
import com.bms.platform.alarm.app.AlarmRuleService;
import com.bms.platform.alarm.web.dto.AlarmDtos;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.web.IdempotencyKeyFilter;
import com.bms.platform.shared.web.PageParams;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 告警规则（M07，contracts/openapi/alarm.yaml）：CRUD 与语义选择器预览。
 */
@RestController
@RequestMapping("/api/v1/alarm-rules")
public class AlarmRuleController {

    private final AlarmAccessGuard accessGuard;

    private final AlarmRuleService ruleService;

    public AlarmRuleController(AlarmAccessGuard accessGuard, AlarmRuleService ruleService) {
        this.accessGuard = accessGuard;
        this.ruleService = ruleService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + AlarmPermissionCodes.RULE_READ + "')")
    public AlarmDtos.RulePage list(@RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) Boolean enabled,
            @RequestParam(required = false) String ruleType) {
        long projectId = accessGuard.requireProject();
        return AlarmWebMapper.toPage(ruleService.list(projectId, PageParams.of(page, size, sort),
                enabled, ruleType));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('" + AlarmPermissionCodes.RULE_WRITE + "')")
    public ResponseEntity<AlarmDtos.RuleResponse> create(
            @RequestHeader(value = IdempotencyKeyFilter.HEADER, required = false) String idempotencyKey,
            @Valid @RequestBody AlarmDtos.RuleUpsertRequest request) {
        requireIdempotencyKey(idempotencyKey);
        long projectId = accessGuard.requireProject();
        var view = ruleService.create(projectId, accessGuard.currentUserId(),
                AlarmWebMapper.toCommand(request));
        return ResponseEntity.status(HttpStatus.CREATED).body(AlarmWebMapper.toResponse(view));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + AlarmPermissionCodes.RULE_READ + "')")
    public AlarmDtos.RuleResponse get(@PathVariable String id) {
        long projectId = accessGuard.requireProject();
        return AlarmWebMapper.toResponse(ruleService.get(projectId, AlarmIds.require(id, "id")));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('" + AlarmPermissionCodes.RULE_WRITE + "')")
    public AlarmDtos.RuleResponse update(@PathVariable String id,
            @Valid @RequestBody AlarmDtos.RuleUpsertRequest request) {
        long projectId = accessGuard.requireProject();
        return AlarmWebMapper.toResponse(ruleService.update(projectId, accessGuard.currentUserId(),
                AlarmIds.require(id, "id"), AlarmWebMapper.toCommand(request)));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('" + AlarmPermissionCodes.RULE_WRITE + "')")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        long projectId = accessGuard.requireProject();
        ruleService.delete(projectId, accessGuard.currentUserId(), AlarmIds.require(id, "id"));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}:preview")
    @PreAuthorize("hasAuthority('" + AlarmPermissionCodes.RULE_READ + "')")
    public AlarmDtos.RulePreviewResponse preview(@PathVariable String id) {
        long projectId = accessGuard.requireProject();
        return AlarmWebMapper.toResponse(ruleService.preview(projectId, AlarmIds.require(id, "id")));
    }

    private static void requireIdempotencyKey(String key) {
        if (key == null || key.isBlank()) {
            throw BizException.invalidArgument("创建告警规则必须携带 Idempotency-Key 请求头");
        }
    }
}
