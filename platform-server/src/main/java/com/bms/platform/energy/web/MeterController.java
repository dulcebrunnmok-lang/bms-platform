package com.bms.platform.energy.web;

import com.bms.platform.energy.api.EnergyPermissionCodes;
import com.bms.platform.energy.app.EnergyAccessGuard;
import com.bms.platform.energy.app.MeterService;
import com.bms.platform.energy.web.dto.EnergyDtos;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.web.IdempotencyKeyFilter;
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
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 计量表、倍率历史与换表记录（M08 T40）。
 */
@RestController
@RequestMapping("/api/v1/meters")
public class MeterController {

    private final EnergyAccessGuard accessGuard;

    private final MeterService meterService;

    public MeterController(EnergyAccessGuard accessGuard, MeterService meterService) {
        this.accessGuard = accessGuard;
        this.meterService = meterService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + EnergyPermissionCodes.METER_READ + "')")
    public EnergyDtos.MeterPage list(@RequestParam(required = false) String energyType,
            @RequestParam(required = false) Boolean enabled) {
        long projectId = accessGuard.requireProject();
        List<EnergyDtos.MeterResponse> items = meterService.list(projectId, energyType, enabled).stream()
                .map(EnergyWebMapper::toResponse).toList();
        return new EnergyDtos.MeterPage(items, items.size(), 1, Math.max(items.size(), 1));
    }

    @GetMapping("/tree")
    @PreAuthorize("hasAuthority('" + EnergyPermissionCodes.METER_READ + "')")
    public List<EnergyDtos.MeterNodeResponse> tree() {
        long projectId = accessGuard.requireProject();
        return meterService.tree(projectId).stream().map(MeterController::toResponse).toList();
    }

    @PostMapping
    @PreAuthorize("hasAuthority('" + EnergyPermissionCodes.METER_WRITE + "')")
    public ResponseEntity<EnergyDtos.MeterResponse> create(
            @RequestHeader(value = IdempotencyKeyFilter.HEADER, required = false) String idempotencyKey,
            @Valid @RequestBody EnergyDtos.MeterRequest request) {
        requireKey(idempotencyKey);
        long projectId = accessGuard.requireProject();
        var view = meterService.create(projectId, accessGuard.currentUserId(),
                EnergyWebMapper.toCommand(request));
        return ResponseEntity.status(HttpStatus.CREATED).body(EnergyWebMapper.toResponse(view));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + EnergyPermissionCodes.METER_READ + "')")
    public EnergyDtos.MeterResponse get(@PathVariable String id) {
        long projectId = accessGuard.requireProject();
        return EnergyWebMapper.toResponse(meterService.get(projectId,
                EnergyWebMapper.requireId(id, "id")));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('" + EnergyPermissionCodes.METER_WRITE + "')")
    public EnergyDtos.MeterResponse update(@PathVariable String id,
            @Valid @RequestBody EnergyDtos.MeterRequest request) {
        long projectId = accessGuard.requireProject();
        return EnergyWebMapper.toResponse(meterService.update(projectId, accessGuard.currentUserId(),
                EnergyWebMapper.requireId(id, "id"), EnergyWebMapper.toCommand(request)));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('" + EnergyPermissionCodes.METER_WRITE + "')")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        long projectId = accessGuard.requireProject();
        meterService.delete(projectId, accessGuard.currentUserId(), EnergyWebMapper.requireId(id, "id"));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/ratios")
    @PreAuthorize("hasAuthority('" + EnergyPermissionCodes.METER_READ + "')")
    public List<EnergyDtos.RatioResponse> ratios(@PathVariable String id) {
        long projectId = accessGuard.requireProject();
        return meterService.ratios(projectId, EnergyWebMapper.requireId(id, "id")).stream()
                .map(EnergyWebMapper::toResponse).toList();
    }

    @PostMapping("/{id}/ratios")
    @PreAuthorize("hasAuthority('" + EnergyPermissionCodes.METER_WRITE + "')")
    public ResponseEntity<EnergyDtos.RatioResponse> addRatio(@PathVariable String id,
            @Valid @RequestBody EnergyDtos.RatioRequest request) {
        long projectId = accessGuard.requireProject();
        var view = meterService.addRatio(projectId, accessGuard.currentUserId(),
                EnergyWebMapper.requireId(id, "id"), EnergyWebMapper.toCommand(request));
        return ResponseEntity.status(HttpStatus.CREATED).body(EnergyWebMapper.toResponse(view));
    }

    @GetMapping("/{id}/replacements")
    @PreAuthorize("hasAuthority('" + EnergyPermissionCodes.METER_READ + "')")
    public List<EnergyDtos.ReplacementResponse> replacements(@PathVariable String id) {
        long projectId = accessGuard.requireProject();
        return meterService.replacements(projectId, EnergyWebMapper.requireId(id, "id")).stream()
                .map(EnergyWebMapper::toResponse).toList();
    }

    @PostMapping("/{id}/replacements")
    @PreAuthorize("hasAuthority('" + EnergyPermissionCodes.METER_WRITE + "')")
    public ResponseEntity<EnergyDtos.ReplacementResponse> addReplacement(@PathVariable String id,
            @Valid @RequestBody EnergyDtos.ReplacementRequest request) {
        long projectId = accessGuard.requireProject();
        var view = meterService.addReplacement(projectId, accessGuard.currentUserId(),
                EnergyWebMapper.requireId(id, "id"), EnergyWebMapper.toCommand(request));
        return ResponseEntity.status(HttpStatus.CREATED).body(EnergyWebMapper.toResponse(view));
    }

    private static void requireKey(String key) {
        if (key == null || key.isBlank()) {
            throw BizException.invalidArgument("创建计量表必须携带 Idempotency-Key 请求头");
        }
    }

    private static EnergyDtos.MeterNodeResponse toResponse(MeterService.MeterNode node) {
        return new EnergyDtos.MeterNodeResponse(EnergyWebMapper.toResponse(node.meter()),
                node.children().stream().map(MeterController::toResponse).toList());
    }
}
