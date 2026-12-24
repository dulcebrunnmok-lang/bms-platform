package com.bms.platform.energy.web;

import com.bms.platform.energy.api.EnergyPermissionCodes;
import com.bms.platform.energy.app.EnergyAccessGuard;
import com.bms.platform.energy.app.EnergyCatalogService;
import com.bms.platform.energy.app.EnergyCommands;
import com.bms.platform.energy.web.dto.EnergyDtos;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 能耗分项、租户、分摊规则与碳排放因子（M08 T40）。
 */
@RestController
@RequestMapping("/api/v1")
public class EnergyModelController {

    private final EnergyAccessGuard accessGuard;

    private final EnergyCatalogService catalogService;

    public EnergyModelController(EnergyAccessGuard accessGuard, EnergyCatalogService catalogService) {
        this.accessGuard = accessGuard;
        this.catalogService = catalogService;
    }

    @GetMapping("/energy-categories")
    @PreAuthorize("hasAuthority('" + EnergyPermissionCodes.CATEGORY_READ + "')")
    public List<EnergyDtos.CategoryResponse> categories() {
        long projectId = accessGuard.requireProject();
        return catalogService.categories(projectId).stream().map(EnergyWebMapper::toResponse).toList();
    }

    @PostMapping("/energy-categories")
    @PreAuthorize("hasAuthority('" + EnergyPermissionCodes.CATEGORY_WRITE + "')")
    public ResponseEntity<EnergyDtos.CategoryResponse> createCategory(
            @Valid @RequestBody EnergyDtos.CategoryRequest request) {
        long projectId = accessGuard.requireProject();
        var view = catalogService.createCategory(projectId, accessGuard.currentUserId(),
                EnergyWebMapper.toCommand(request));
        return ResponseEntity.status(HttpStatus.CREATED).body(EnergyWebMapper.toResponse(view));
    }

    @GetMapping("/tenants")
    @PreAuthorize("hasAuthority('" + EnergyPermissionCodes.TENANT_READ + "')")
    public List<EnergyDtos.TenantResponse> tenants() {
        long projectId = accessGuard.requireProject();
        return catalogService.tenants(projectId).stream().map(EnergyWebMapper::toResponse).toList();
    }

    @PostMapping("/tenants")
    @PreAuthorize("hasAuthority('" + EnergyPermissionCodes.TENANT_WRITE + "')")
    public ResponseEntity<EnergyDtos.TenantResponse> createTenant(
            @Valid @RequestBody EnergyDtos.TenantRequest request) {
        long projectId = accessGuard.requireProject();
        var view = catalogService.createTenant(projectId, accessGuard.currentUserId(),
                EnergyWebMapper.toCommand(request));
        return ResponseEntity.status(HttpStatus.CREATED).body(EnergyWebMapper.toResponse(view));
    }

    @GetMapping("/allocations")
    @PreAuthorize("hasAuthority('" + EnergyPermissionCodes.ALLOCATION_READ + "')")
    public List<EnergyDtos.AllocationResponse> allocations(@RequestParam(required = false) String meterId) {
        long projectId = accessGuard.requireProject();
        return catalogService.allocations(projectId, EnergyWebMapper.id(meterId, "meterId")).stream()
                .map(EnergyWebMapper::toResponse).toList();
    }

    @PostMapping("/allocations")
    @PreAuthorize("hasAuthority('" + EnergyPermissionCodes.ALLOCATION_WRITE + "')")
    public ResponseEntity<EnergyDtos.AllocationResponse> createAllocation(
            @Valid @RequestBody EnergyDtos.AllocationRequest request) {
        long projectId = accessGuard.requireProject();
        var view = catalogService.createAllocation(projectId, accessGuard.currentUserId(),
                EnergyWebMapper.toCommand(request));
        return ResponseEntity.status(HttpStatus.CREATED).body(EnergyWebMapper.toResponse(view));
    }

    @GetMapping("/carbon-factors")
    @PreAuthorize("hasAuthority('" + EnergyPermissionCodes.CARBON_READ + "')")
    public List<EnergyDtos.CarbonFactorResponse> carbonFactors(
            @RequestParam(required = false) String energyType,
            @RequestParam(required = false) Integer year) {
        long projectId = accessGuard.requireProject();
        return catalogService.carbonFactors(projectId, energyType, year).stream()
                .map(EnergyWebMapper::toResponse).toList();
    }

    @PostMapping("/carbon-factors:import")
    @PreAuthorize("hasAuthority('" + EnergyPermissionCodes.CARBON_WRITE + "')")
    public EnergyDtos.CarbonImportResponse importCarbonFactors(
            @Valid @RequestBody EnergyDtos.CarbonImportRequest request) {
        long projectId = accessGuard.requireProject();
        List<EnergyCommands.CarbonFactorCommand> commands = request.factors().stream()
                .map(EnergyWebMapper::toCommand).toList();
        return new EnergyDtos.CarbonImportResponse(
                catalogService.importCarbonFactors(projectId, accessGuard.currentUserId(), commands));
    }
}
