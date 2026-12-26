package com.bms.platform.asset.web;

import com.bms.platform.asset.api.AssetPermissionCodes;
import com.bms.platform.asset.app.AssetAccessGuard;
import com.bms.platform.asset.app.PointCommand;
import com.bms.platform.asset.app.PointService;
import com.bms.platform.asset.app.TagSuggestionService;
import com.bms.platform.asset.app.view.PointView;
import com.bms.platform.asset.web.dto.PointResponse;
import com.bms.platform.asset.web.dto.PointUpsertRequest;
import com.bms.platform.asset.web.dto.TagSuggestionRequest;
import com.bms.platform.asset.web.dto.TagSuggestionResponse;
import com.bms.platform.asset.web.dto.UpdatePointTagsRequest;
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
 * 点位（M02）：CRUD /points、PUT /points/{id}/tags。
 */
@RestController
@RequestMapping("/api/v1/points")
public class PointController {

    private final PointService pointService;

    private final TagSuggestionService tagSuggestionService;

    private final AssetAccessGuard accessGuard;

    private final AssetWebMapper mapper;

    public PointController(PointService pointService, TagSuggestionService tagSuggestionService,
            AssetAccessGuard accessGuard, AssetWebMapper mapper) {
        this.pointService = pointService;
        this.tagSuggestionService = tagSuggestionService;
        this.accessGuard = accessGuard;
        this.mapper = mapper;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.POINT_READ + "')")
    public PageResult<PointResponse> list(@RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String markers,
            @RequestParam(required = false) String semanticKey,
            @RequestParam(required = false) String equipType,
            @RequestParam(required = false) String spaceId,
            @RequestParam(required = false) String gatewayId,
            @RequestParam(required = false) Boolean writable,
            @RequestParam(required = false) String keyword) {
        long projectId = accessGuard.requireProject();
        PageResult<PointView> result = pointService.list(projectId, PageParams.of(page, size, sort), markers,
                semanticKey, equipType, AssetIds.parseNullable(spaceId, "spaceId"),
                AssetIds.parseNullable(gatewayId, "gatewayId"), writable, keyword);
        List<PointResponse> items = result.items().stream().map(mapper::toResponse).toList();
        return new PageResult<>(items, result.total(), result.page(), result.size());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.POINT_READ + "')")
    public PointResponse get(@PathVariable String id) {
        long projectId = accessGuard.requireProject();
        return mapper.toResponse(pointService.get(projectId, AssetIds.require(id, "id")));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.POINT_WRITE + "')")
    public ResponseEntity<PointResponse> create(@Valid @RequestBody PointUpsertRequest request) {
        long projectId = accessGuard.requireProject();
        PointView view = pointService.create(projectId, toCommand(request));
        return ResponseEntity.status(HttpStatus.CREATED).body(mapper.toResponse(view));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.POINT_WRITE + "')")
    public PointResponse update(@PathVariable String id, @Valid @RequestBody PointUpsertRequest request) {
        long projectId = accessGuard.requireProject();
        return mapper.toResponse(pointService.update(projectId, AssetIds.require(id, "id"), toCommand(request)));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.POINT_WRITE + "')")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        long projectId = accessGuard.requireProject();
        pointService.delete(projectId, AssetIds.require(id, "id"));
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/{id}/tags")
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.POINT_WRITE + "')")
    public PointResponse updateTags(@PathVariable String id, @Valid @RequestBody UpdatePointTagsRequest request) {
        long projectId = accessGuard.requireProject();
        return mapper.toResponse(pointService.updateTags(projectId, AssetIds.require(id, "id"),
                request.markers(), request.tagValues()));
    }

    @PostMapping("/tag-suggestions")
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.POINT_READ + "')")
    public List<TagSuggestionResponse> suggestTags(@Valid @RequestBody TagSuggestionRequest request) {
        long projectId = accessGuard.requireProject();
        List<Long> pointIds = request.pointIds().stream().map(id -> AssetIds.require(id, "pointIds")).toList();
        return tagSuggestionService.suggest(projectId, pointIds).stream().map(mapper::toResponse).toList();
    }

    private static PointCommand toCommand(PointUpsertRequest request) {
        return new PointCommand(request.code(), request.name(),
                AssetIds.parseNullable(request.equipId(), "equipId"),
                AssetIds.parseNullable(request.spaceId(), "spaceId"),
                request.sourceType(), request.valueType(),
                AssetIds.parseNullable(request.fieldDeviceId(), "fieldDeviceId"),
                request.address(), request.expression(), request.transform(), request.unit(), request.precision(),
                request.validMin(), request.validMax(), request.enumMap(), request.acquireMode(), request.pollS(),
                request.storeDeadband(), request.heartbeatS(), request.writable(), request.writePolicy(),
                request.markers(), request.tagValues(), request.enabled(), request.version());
    }
}
