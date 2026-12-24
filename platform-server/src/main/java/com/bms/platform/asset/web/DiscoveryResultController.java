package com.bms.platform.asset.web;

import com.bms.platform.asset.api.AssetPermissionCodes;
import com.bms.platform.asset.app.AssetAccessGuard;
import com.bms.platform.asset.app.DiscoveryService;
import com.bms.platform.asset.web.dto.AdoptDiscoveryResultsRequest;
import com.bms.platform.asset.web.dto.AdoptResultResponse;
import com.bms.platform.asset.web.dto.DiscoveryResultResponse;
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
 * 设备自动发现结果（M02）：暂存区查询与人工采纳。
 */
@RestController
@RequestMapping("/api/v1")
public class DiscoveryResultController {

    private final DiscoveryService discoveryService;

    private final AssetAccessGuard accessGuard;

    private final AssetWebMapper mapper;

    public DiscoveryResultController(DiscoveryService discoveryService, AssetAccessGuard accessGuard,
            AssetWebMapper mapper) {
        this.discoveryService = discoveryService;
        this.accessGuard = accessGuard;
        this.mapper = mapper;
    }

    @GetMapping("/discovery-results")
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.GATEWAY_READ + "')")
    public List<DiscoveryResultResponse> list(@RequestParam(required = false) String gatewayId,
            @RequestParam(required = false) String reqId) {
        long projectId = accessGuard.requireProject();
        return discoveryService.listResults(projectId, AssetIds.parseNullable(gatewayId, "gatewayId"), reqId)
                .stream()
                .map(mapper::toResponse)
                .toList();
    }

    @PostMapping("/discovery-results:adopt")
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.GATEWAY_WRITE + "')")
    public ResponseEntity<AdoptResultResponse> adopt(@Valid @RequestBody AdoptDiscoveryResultsRequest request) {
        long projectId = accessGuard.requireProject();
        List<Long> resultIds = request.resultIds().stream().map(id -> AssetIds.require(id, "resultIds")).toList();
        AdoptResultResponse response = mapper.toResponse(discoveryService.adopt(projectId, resultIds,
                AssetIds.require(request.channelId(), "channelId")));
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }
}
