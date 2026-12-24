package com.bms.platform.asset.web;

import com.bms.platform.asset.api.AssetPermissionCodes;
import com.bms.platform.asset.app.AssetAccessGuard;
import com.bms.platform.asset.app.ChannelCommand;
import com.bms.platform.asset.app.ChannelService;
import com.bms.platform.asset.web.dto.ChannelResponse;
import com.bms.platform.asset.web.dto.ChannelUpsertRequest;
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
 * 通道（M02）：CRUD /channels。
 */
@RestController
@RequestMapping("/api/v1/channels")
public class ChannelController {

    private final ChannelService channelService;

    private final AssetAccessGuard accessGuard;

    private final AssetWebMapper mapper;

    public ChannelController(ChannelService channelService, AssetAccessGuard accessGuard, AssetWebMapper mapper) {
        this.channelService = channelService;
        this.accessGuard = accessGuard;
        this.mapper = mapper;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.CHANNEL_READ + "')")
    public List<ChannelResponse> list(@RequestParam String gatewayId) {
        long projectId = accessGuard.requireProject();
        return channelService.list(projectId, AssetIds.require(gatewayId, "gatewayId")).stream()
                .map(mapper::toResponse)
                .toList();
    }

    @PostMapping
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.CHANNEL_WRITE + "')")
    public ResponseEntity<ChannelResponse> create(@Valid @RequestBody ChannelUpsertRequest request) {
        long projectId = accessGuard.requireProject();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(mapper.toResponse(channelService.create(projectId, toCommand(request))));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.CHANNEL_WRITE + "')")
    public ChannelResponse update(@PathVariable String id, @Valid @RequestBody ChannelUpsertRequest request) {
        long projectId = accessGuard.requireProject();
        return mapper.toResponse(channelService.update(projectId, AssetIds.require(id, "id"), toCommand(request)));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.CHANNEL_WRITE + "')")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        long projectId = accessGuard.requireProject();
        channelService.delete(projectId, AssetIds.require(id, "id"));
        return ResponseEntity.noContent().build();
    }

    private static ChannelCommand toCommand(ChannelUpsertRequest request) {
        return new ChannelCommand(AssetIds.parseNullable(request.gatewayId(), "gatewayId"), request.name(),
                request.protocol(), request.params(), request.enabled());
    }
}
