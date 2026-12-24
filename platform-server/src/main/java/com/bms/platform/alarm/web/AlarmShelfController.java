package com.bms.platform.alarm.web;

import com.bms.platform.alarm.api.AlarmPermissionCodes;
import com.bms.platform.alarm.app.AlarmAccessGuard;
import com.bms.platform.alarm.app.AlarmShelfService;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 告警屏蔽（M07，contracts/openapi/alarm.yaml）：检修期间抑制告警，到期自动解除。
 */
@RestController
@RequestMapping("/api/v1/alarm-shelves")
public class AlarmShelfController {

    private final AlarmAccessGuard accessGuard;

    private final AlarmShelfService shelfService;

    public AlarmShelfController(AlarmAccessGuard accessGuard, AlarmShelfService shelfService) {
        this.accessGuard = accessGuard;
        this.shelfService = shelfService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + AlarmPermissionCodes.SHELF_READ + "')")
    public List<AlarmDtos.ShelfResponse> list(@RequestParam(required = false) Boolean active) {
        long projectId = accessGuard.requireProject();
        return shelfService.list(projectId, active).stream().map(AlarmWebMapper::toResponse).toList();
    }

    @PostMapping
    @PreAuthorize("hasAuthority('" + AlarmPermissionCodes.SHELF_WRITE + "')")
    public ResponseEntity<AlarmDtos.ShelfResponse> create(
            @Valid @RequestBody AlarmDtos.ShelfUpsertRequest request) {
        long projectId = accessGuard.requireProject();
        var view = shelfService.create(projectId, accessGuard.currentUserId(),
                AlarmWebMapper.toCommand(request));
        return ResponseEntity.status(HttpStatus.CREATED).body(AlarmWebMapper.toResponse(view));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('" + AlarmPermissionCodes.SHELF_WRITE + "')")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        long projectId = accessGuard.requireProject();
        shelfService.delete(projectId, accessGuard.currentUserId(), AlarmIds.require(id, "id"));
        return ResponseEntity.noContent().build();
    }
}
