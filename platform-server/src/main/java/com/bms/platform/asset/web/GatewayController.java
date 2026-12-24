package com.bms.platform.asset.web;

import com.bms.platform.asset.api.AssetPermissionCodes;
import com.bms.platform.asset.app.AssetAccessGuard;
import com.bms.platform.asset.app.DiscoveryService;
import com.bms.platform.asset.app.GatewayCommand;
import com.bms.platform.asset.app.GatewayService;
import com.bms.platform.asset.app.view.GatewayView;
import com.bms.platform.asset.web.dto.ConfigStatusResponse;
import com.bms.platform.asset.web.dto.DiscoverRequest;
import com.bms.platform.asset.web.dto.GatewayResponse;
import com.bms.platform.asset.web.dto.GatewayUpsertRequest;
import com.bms.platform.shared.web.PageParams;
import com.bms.platform.shared.web.PageResult;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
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
 * 采集网关（M02）：CRUD /gateways、配置状态、发起设备自动发现。
 */
@RestController
@RequestMapping("/api/v1/gateways")
public class GatewayController {

    private final GatewayService gatewayService;

    private final DiscoveryService discoveryService;

    private final AssetAccessGuard accessGuard;

    private final AssetWebMapper mapper;

    public GatewayController(GatewayService gatewayService, DiscoveryService discoveryService,
            AssetAccessGuard accessGuard, AssetWebMapper mapper) {
        this.gatewayService = gatewayService;
        this.discoveryService = discoveryService;
        this.accessGuard = accessGuard;
        this.mapper = mapper;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.GATEWAY_READ + "')")
    public PageResult<GatewayResponse> list(@RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String sort) {
        long projectId = accessGuard.requireProject();
        PageResult<GatewayView> result = gatewayService.list(projectId, PageParams.of(page, size, sort));
        List<GatewayResponse> items = result.items().stream().map(mapper::toResponse).toList();
        return new PageResult<>(items, result.total(), result.page(), result.size());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.GATEWAY_READ + "')")
    public GatewayResponse get(@PathVariable String id) {
        long projectId = accessGuard.requireProject();
        return mapper.toResponse(gatewayService.get(projectId, AssetIds.require(id, "id")));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.GATEWAY_WRITE + "')")
    public ResponseEntity<GatewayResponse> create(@Valid @RequestBody GatewayUpsertRequest request) {
        long projectId = accessGuard.requireProject();
        GatewayView view = gatewayService.create(projectId, toCommand(request));
        return ResponseEntity.status(HttpStatus.CREATED).body(mapper.toResponse(view));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.GATEWAY_WRITE + "')")
    public GatewayResponse update(@PathVariable String id, @Valid @RequestBody GatewayUpsertRequest request) {
        long projectId = accessGuard.requireProject();
        return mapper.toResponse(gatewayService.update(projectId, AssetIds.require(id, "id"), toCommand(request)));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.GATEWAY_WRITE + "')")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        long projectId = accessGuard.requireProject();
        gatewayService.delete(projectId, AssetIds.require(id, "id"));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/config-status")
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.GATEWAY_READ + "')")
    public ConfigStatusResponse configStatus(@PathVariable String id) {
        long projectId = accessGuard.requireProject();
        return mapper.toResponse(gatewayService.configStatus(projectId, AssetIds.require(id, "id")));
    }

    @PostMapping("/{id}:discover")
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.GATEWAY_WRITE + "')")
    public ResponseEntity<Map<String, String>> discover(@PathVariable String id,
            @Valid @RequestBody DiscoverRequest request) {
        long projectId = accessGuard.requireProject();
        String reqId = discoveryService.discover(projectId, AssetIds.require(id, "id"),
                AssetIds.require(request.channelId(), "channelId"), request.kind(), request.params());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of("reqId", reqId));
    }

    private static GatewayCommand toCommand(GatewayUpsertRequest request) {
        return new GatewayCommand(request.code(), request.name(),
                AssetIds.parseNullable(request.spaceId(), "spaceId"), request.certFingerprint(),
                request.enabled(), request.version());
    }
}
