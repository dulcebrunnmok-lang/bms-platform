package com.bms.platform.asset.web;

import com.bms.platform.asset.api.AssetPermissionCodes;
import com.bms.platform.asset.app.AssetAccessGuard;
import com.bms.platform.asset.app.FieldDeviceCommand;
import com.bms.platform.asset.app.FieldDeviceService;
import com.bms.platform.asset.web.dto.FieldDeviceResponse;
import com.bms.platform.asset.web.dto.FieldDeviceUpsertRequest;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 通信设备（M02）：CRUD /field-devices。
 */
@RestController
@RequestMapping("/api/v1/field-devices")
public class FieldDeviceController {

    private final FieldDeviceService fieldDeviceService;

    private final AssetAccessGuard accessGuard;

    private final AssetWebMapper mapper;

    public FieldDeviceController(FieldDeviceService fieldDeviceService, AssetAccessGuard accessGuard,
            AssetWebMapper mapper) {
        this.fieldDeviceService = fieldDeviceService;
        this.accessGuard = accessGuard;
        this.mapper = mapper;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.DEVICE_READ + "')")
    public List<FieldDeviceResponse> list(@RequestParam(required = false) String channelId) {
        long projectId = accessGuard.requireProject();
        return fieldDeviceService.list(projectId, AssetIds.parseNullable(channelId, "channelId")).stream()
                .map(mapper::toResponse)
                .toList();
    }

    @PostMapping
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.DEVICE_WRITE + "')")
    public ResponseEntity<FieldDeviceResponse> create(@Valid @RequestBody FieldDeviceUpsertRequest request) {
        long projectId = accessGuard.requireProject();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(mapper.toResponse(fieldDeviceService.create(projectId, toCommand(request))));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.DEVICE_WRITE + "')")
    public FieldDeviceResponse update(@PathVariable String id,
            @Valid @RequestBody FieldDeviceUpsertRequest request) {
        long projectId = accessGuard.requireProject();
        return mapper.toResponse(
                fieldDeviceService.update(projectId, AssetIds.require(id, "id"), toCommand(request)));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.DEVICE_WRITE + "')")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        long projectId = accessGuard.requireProject();
        fieldDeviceService.delete(projectId, AssetIds.require(id, "id"));
        return ResponseEntity.noContent().build();
    }

    private static FieldDeviceCommand toCommand(FieldDeviceUpsertRequest request) {
        return new FieldDeviceCommand(AssetIds.parseNullable(request.channelId(), "channelId"), request.name(),
                request.address(), request.vendor(), request.model(), request.defaultPollS(), request.enabled());
    }
}
