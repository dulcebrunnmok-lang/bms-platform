package com.bms.platform.alarm.web;

import com.bms.platform.alarm.api.AlarmPermissionCodes;
import com.bms.platform.alarm.app.AlarmAccessGuard;
import com.bms.platform.alarm.app.NotifyPolicyService;
import com.bms.platform.alarm.app.NotifyPolicyUpsertCommand;
import com.bms.platform.alarm.app.view.NotifyPolicyView;
import com.bms.platform.alarm.web.dto.AlarmDtos;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 通知策略（M07，contracts/openapi/alarm.yaml）：站内/短信/企业微信/钉钉与升级设置。
 */
@RestController
@RequestMapping("/api/v1/notify-policies")
public class NotifyPolicyController {

    private final AlarmAccessGuard accessGuard;

    private final NotifyPolicyService policyService;

    public NotifyPolicyController(AlarmAccessGuard accessGuard, NotifyPolicyService policyService) {
        this.accessGuard = accessGuard;
        this.policyService = policyService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + AlarmPermissionCodes.NOTIFY_READ + "')")
    public List<AlarmDtos.NotifyPolicyResponse> list() {
        long projectId = accessGuard.requireProject();
        return policyService.list(projectId).stream().map(NotifyPolicyController::toResponse).toList();
    }

    @PostMapping
    @PreAuthorize("hasAuthority('" + AlarmPermissionCodes.NOTIFY_WRITE + "')")
    public ResponseEntity<AlarmDtos.NotifyPolicyResponse> create(
            @Valid @RequestBody AlarmDtos.NotifyPolicyUpsertRequest request) {
        long projectId = accessGuard.requireProject();
        var view = policyService.create(projectId, accessGuard.currentUserId(), toCommand(request));
        return ResponseEntity.status(HttpStatus.CREATED).body(toResponse(view));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('" + AlarmPermissionCodes.NOTIFY_WRITE + "')")
    public AlarmDtos.NotifyPolicyResponse update(@PathVariable String id,
            @Valid @RequestBody AlarmDtos.NotifyPolicyUpsertRequest request) {
        long projectId = accessGuard.requireProject();
        return toResponse(policyService.update(projectId, accessGuard.currentUserId(),
                AlarmIds.require(id, "id"), toCommand(request)));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('" + AlarmPermissionCodes.NOTIFY_WRITE + "')")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        long projectId = accessGuard.requireProject();
        policyService.delete(projectId, accessGuard.currentUserId(), AlarmIds.require(id, "id"));
        return ResponseEntity.noContent().build();
    }

    private static NotifyPolicyUpsertCommand toCommand(AlarmDtos.NotifyPolicyUpsertRequest request) {
        return new NotifyPolicyUpsertCommand(request.name(), request.channels(),
                request.escalateAfterMinutes(), request.enabled());
    }

    private static AlarmDtos.NotifyPolicyResponse toResponse(NotifyPolicyView view) {
        return new AlarmDtos.NotifyPolicyResponse(Long.toString(view.id()),
                Long.toString(view.projectId()), view.name(), view.channels(),
                view.escalateAfterMinutes(), view.enabled(), view.createdAt(), view.updatedAt());
    }
}
