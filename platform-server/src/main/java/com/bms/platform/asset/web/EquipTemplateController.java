package com.bms.platform.asset.web;

import com.bms.platform.asset.api.AssetPermissionCodes;
import com.bms.platform.asset.app.AssetAccessGuard;
import com.bms.platform.asset.app.EquipTemplateService;
import com.bms.platform.asset.app.view.CompletenessView;
import com.bms.platform.asset.app.view.EquipTemplateView;
import com.bms.platform.asset.web.dto.CompletenessResponse;
import com.bms.platform.asset.web.dto.EquipTemplateResponse;
import com.bms.platform.asset.web.dto.EquipmentResponse;
import com.bms.platform.asset.web.dto.TemplateCreateRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 设备模板（M02，T13）：模板字典、按模板创建设备、完整性检查。
 *
 * <p>路径写在方法上而不是类上，是为了让 {@code /equipments:from-template} 保持契约中的字面量。
 */
@RestController
@RequestMapping("/api/v1")
public class EquipTemplateController {

    private final EquipTemplateService equipTemplateService;

    private final AssetAccessGuard accessGuard;

    private final AssetWebMapper mapper;

    public EquipTemplateController(EquipTemplateService equipTemplateService, AssetAccessGuard accessGuard,
            AssetWebMapper mapper) {
        this.equipTemplateService = equipTemplateService;
        this.accessGuard = accessGuard;
        this.mapper = mapper;
    }

    @GetMapping("/equip-templates")
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.EQUIPMENT_READ + "')")
    public List<EquipTemplateResponse> list(@RequestParam(required = false) String equipType) {
        long projectId = accessGuard.requireProject();
        return equipTemplateService.list(projectId, equipType).stream().map(mapper::toResponse).toList();
    }

    @PostMapping("/equipments:from-template")
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.EQUIPMENT_WRITE + "')")
    public ResponseEntity<EquipmentResponse> createFromTemplate(@Valid @RequestBody TemplateCreateRequest request) {
        long projectId = accessGuard.requireProject();
        return ResponseEntity.status(HttpStatus.CREATED).body(mapper.toResponse(
                equipTemplateService.createFromTemplate(projectId,
                        AssetIds.require(request.templateId(), "templateId"),
                        request.code(), request.name(),
                        AssetIds.require(request.spaceId(), "spaceId"),
                        AssetIds.parseNullable(request.parentId(), "parentId"))));
    }

    @GetMapping("/equipments/{id}/completeness")
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.EQUIPMENT_READ + "')")
    public CompletenessResponse completeness(@PathVariable String id) {
        long projectId = accessGuard.requireProject();
        CompletenessView view = equipTemplateService.completeness(projectId, AssetIds.require(id, "id"));
        List<CompletenessResponse.MissingPoint> missing = view.missing().stream()
                .map(item -> new CompletenessResponse.MissingPoint(item.semanticKey(), item.valueType(),
                        item.required()))
                .toList();
        return new CompletenessResponse(String.valueOf(view.equipmentId()), view.complete(), missing);
    }
}
