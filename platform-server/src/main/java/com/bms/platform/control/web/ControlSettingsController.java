package com.bms.platform.control.web;

import com.bms.platform.control.api.ControlPermissionCodes;
import com.bms.platform.control.app.ControlAccessGuard;
import com.bms.platform.control.app.ControlSettingsService;
import com.bms.platform.control.domain.ControlSettings;
import com.bms.platform.control.web.dto.ControlSettingsRequest;
import com.bms.platform.control.web.dto.ControlSettingsResponse;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 项目控制设置（M06）：GET/PUT /control/settings。
 */
@RestController
@RequestMapping("/api/v1/control/settings")
public class ControlSettingsController {

    private final ControlAccessGuard accessGuard;

    private final ControlSettingsService settingsService;

    public ControlSettingsController(ControlAccessGuard accessGuard, ControlSettingsService settingsService) {
        this.accessGuard = accessGuard;
        this.settingsService = settingsService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + ControlPermissionCodes.SETTING_READ + "')")
    public ControlSettingsResponse get() {
        return ControlWebMapper.toResponse(settingsService.get(accessGuard.requireProject()));
    }

    @PutMapping
    @PreAuthorize("hasAuthority('" + ControlPermissionCodes.SETTING_WRITE + "')")
    public ControlSettingsResponse update(@Valid @RequestBody ControlSettingsRequest request) {
        long projectId = accessGuard.requireProject();
        long userId = accessGuard.currentUserId();
        ControlSettings saved = settingsService.update(projectId, userId, ControlWebMapper.toSettings(request));
        return ControlWebMapper.toResponse(saved);
    }
}
