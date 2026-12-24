package com.bms.platform.asset.web;

import com.bms.platform.asset.api.AssetPermissionCodes;
import com.bms.platform.asset.app.AssetAccessGuard;
import com.bms.platform.asset.app.SpaceCommand;
import com.bms.platform.asset.app.SpaceService;
import com.bms.platform.asset.app.view.SpaceNodeView;
import com.bms.platform.asset.app.view.SpaceView;
import com.bms.platform.asset.domain.SpaceType;
import com.bms.platform.asset.web.dto.MoveSpaceRequest;
import com.bms.platform.asset.web.dto.SpaceNodeResponse;
import com.bms.platform.asset.web.dto.SpaceResponse;
import com.bms.platform.asset.web.dto.SpaceUpsertRequest;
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
 * 空间树（M02）：CRUD /spaces、/spaces/tree、/spaces/{id}:move。
 */
@RestController
@RequestMapping("/api/v1/spaces")
public class SpaceController {

    private final SpaceService spaceService;

    private final AssetAccessGuard accessGuard;

    private final AssetWebMapper mapper;

    public SpaceController(SpaceService spaceService, AssetAccessGuard accessGuard, AssetWebMapper mapper) {
        this.spaceService = spaceService;
        this.accessGuard = accessGuard;
        this.mapper = mapper;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.SPACE_READ + "')")
    public PageResult<SpaceResponse> list(@RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String parentId,
            @RequestParam(required = false) SpaceType type) {
        long projectId = accessGuard.requireProject();
        PageResult<SpaceView> result = spaceService.list(projectId, PageParams.of(page, size, sort),
                AssetIds.parseNullable(parentId, "parentId"), type);
        List<SpaceResponse> items = result.items().stream().map(mapper::toResponse).toList();
        return new PageResult<>(items, result.total(), result.page(), result.size());
    }

    @GetMapping("/tree")
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.SPACE_READ + "')")
    public List<SpaceNodeResponse> tree(@RequestParam(required = false) String spaceId) {
        long projectId = accessGuard.requireProject();
        return spaceService.tree(projectId, AssetIds.parseNullable(spaceId, "spaceId")).stream()
                .map(this::toNode)
                .toList();
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.SPACE_READ + "')")
    public SpaceResponse get(@PathVariable String id) {
        long projectId = accessGuard.requireProject();
        return mapper.toResponse(spaceService.get(projectId, AssetIds.require(id, "id")));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.SPACE_WRITE + "')")
    public ResponseEntity<SpaceResponse> create(@Valid @RequestBody SpaceUpsertRequest request) {
        long projectId = accessGuard.requireProject();
        SpaceView view = spaceService.create(projectId, toCommand(request));
        return ResponseEntity.status(HttpStatus.CREATED).body(mapper.toResponse(view));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.SPACE_WRITE + "')")
    public SpaceResponse update(@PathVariable String id, @Valid @RequestBody SpaceUpsertRequest request) {
        long projectId = accessGuard.requireProject();
        return mapper.toResponse(spaceService.update(projectId, AssetIds.require(id, "id"), toCommand(request)));
    }

    @PostMapping("/{id}:move")
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.SPACE_WRITE + "')")
    public SpaceResponse move(@PathVariable String id, @RequestBody MoveSpaceRequest request) {
        long projectId = accessGuard.requireProject();
        return mapper.toResponse(spaceService.move(projectId, AssetIds.require(id, "id"),
                AssetIds.parseNullable(request.newParentId(), "newParentId"), request.sortNo()));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.SPACE_WRITE + "')")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        long projectId = accessGuard.requireProject();
        spaceService.delete(projectId, AssetIds.require(id, "id"));
        return ResponseEntity.noContent().build();
    }

    private SpaceNodeResponse toNode(SpaceNodeView view) {
        SpaceNodeResponse response = mapper.toNode(view.space());
        response.setChildren(view.children().stream().map(this::toNode).toList());
        return response;
    }

    private static SpaceCommand toCommand(SpaceUpsertRequest request) {
        return new SpaceCommand(request.type(), request.code(), request.name(),
                AssetIds.parseNullable(request.parentId(), "parentId"), request.sortNo(), request.areaM2(),
                request.usageType(), request.floorNo(), request.markers(), request.tagValues(), request.version());
    }
}
