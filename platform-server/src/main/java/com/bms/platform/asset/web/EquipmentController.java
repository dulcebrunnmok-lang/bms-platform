package com.bms.platform.asset.web;

import com.bms.platform.asset.api.AssetPermissionCodes;
import com.bms.platform.asset.app.AssetAccessGuard;
import com.bms.platform.asset.app.EquipmentCommand;
import com.bms.platform.asset.app.EquipmentService;
import com.bms.platform.asset.app.view.EquipmentView;
import com.bms.platform.asset.web.dto.EquipmentResponse;
import com.bms.platform.asset.web.dto.EquipmentUpsertRequest;
import com.bms.platform.shared.web.PageParams;
import com.bms.platform.shared.web.PageResult;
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
 * 逻辑设备（M02）：CRUD /equipments。
 */
@RestController
@RequestMapping("/api/v1/equipments")
public class EquipmentController {

    private final EquipmentService equipmentService;

    private final AssetAccessGuard accessGuard;

    private final AssetWebMapper mapper;

    public EquipmentController(EquipmentService equipmentService, AssetAccessGuard accessGuard,
            AssetWebMapper mapper) {
        this.equipmentService = equipmentService;
        this.accessGuard = accessGuard;
        this.mapper = mapper;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.EQUIPMENT_READ + "')")
    public PageResult<EquipmentResponse> list(@RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String spaceId,
            @RequestParam(required = false) String equipType,
            @RequestParam(required = false) String markers,
            @RequestParam(required = false) String keyword) {
        long projectId = accessGuard.requireProject();
        PageResult<EquipmentView> result = equipmentService.list(projectId, PageParams.of(page, size, sort),
                AssetIds.parseNullable(spaceId, "spaceId"), equipType, markers, keyword);
        List<EquipmentResponse> items = result.items().stream().map(mapper::toResponse).toList();
        return new PageResult<>(items, result.total(), result.page(), result.size());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.EQUIPMENT_READ + "')")
    public EquipmentResponse get(@PathVariable String id) {
        long projectId = accessGuard.requireProject();
        return mapper.toResponse(equipmentService.get(projectId, AssetIds.require(id, "id")));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.EQUIPMENT_WRITE + "')")
    public ResponseEntity<EquipmentResponse> create(@Valid @RequestBody EquipmentUpsertRequest request) {
        long projectId = accessGuard.requireProject();
        EquipmentView view = equipmentService.create(projectId, toCommand(request));
        return ResponseEntity.status(HttpStatus.CREATED).body(mapper.toResponse(view));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.EQUIPMENT_WRITE + "')")
    public EquipmentResponse update(@PathVariable String id, @Valid @RequestBody EquipmentUpsertRequest request) {
        long projectId = accessGuard.requireProject();
        return mapper.toResponse(equipmentService.update(projectId, AssetIds.require(id, "id"), toCommand(request)));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.EQUIPMENT_WRITE + "')")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        long projectId = accessGuard.requireProject();
        equipmentService.delete(projectId, AssetIds.require(id, "id"));
        return ResponseEntity.noContent().build();
    }

    private static EquipmentCommand toCommand(EquipmentUpsertRequest request) {
        return new EquipmentCommand(request.code(), request.name(), request.equipType(),
                AssetIds.parseNullable(request.templateId(), "templateId"),
                AssetIds.require(request.spaceId(), "spaceId"),
                AssetIds.parseNullable(request.parentId(), "parentId"),
                request.vendor(), request.model(), request.serialNo(), request.ratedPowerKw(),
                request.installDate(), request.planX(), request.planY(),
                request.markers(), request.tagValues(), request.version());
    }
}
