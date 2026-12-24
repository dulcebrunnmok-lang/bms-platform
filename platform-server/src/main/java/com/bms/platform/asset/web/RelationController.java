package com.bms.platform.asset.web;

import com.bms.platform.asset.api.AssetPermissionCodes;
import com.bms.platform.asset.app.AssetAccessGuard;
import com.bms.platform.asset.app.RelationCommand;
import com.bms.platform.asset.app.RelationService;
import com.bms.platform.asset.app.view.RelationView;
import com.bms.platform.asset.domain.EntityKind;
import com.bms.platform.asset.web.dto.RelationResponse;
import com.bms.platform.asset.web.dto.RelationUpsertRequest;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 语义关系（M02）：GET/POST /relations、DELETE /relations/{id}。
 */
@RestController
@RequestMapping("/api/v1/relations")
public class RelationController {

    private final RelationService relationService;

    private final AssetAccessGuard accessGuard;

    private final AssetWebMapper mapper;

    public RelationController(RelationService relationService, AssetAccessGuard accessGuard,
            AssetWebMapper mapper) {
        this.relationService = relationService;
        this.accessGuard = accessGuard;
        this.mapper = mapper;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.RELATION_READ + "')")
    public PageResult<RelationResponse> list(@RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) EntityKind srcKind,
            @RequestParam(required = false) String srcId) {
        long projectId = accessGuard.requireProject();
        PageResult<RelationView> result = relationService.list(projectId, PageParams.of(page, size, sort),
                srcKind, AssetIds.parseNullable(srcId, "srcId"));
        List<RelationResponse> items = result.items().stream().map(mapper::toResponse).toList();
        return new PageResult<>(items, result.total(), result.page(), result.size());
    }

    @PostMapping
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.RELATION_WRITE + "')")
    public ResponseEntity<RelationResponse> create(@Valid @RequestBody RelationUpsertRequest request) {
        long projectId = accessGuard.requireProject();
        RelationView view = relationService.create(projectId, new RelationCommand(
                request.srcKind(), AssetIds.require(request.srcId(), "srcId"), request.relType(),
                request.dstKind(), AssetIds.require(request.dstId(), "dstId")));
        return ResponseEntity.status(HttpStatus.CREATED).body(mapper.toResponse(view));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('" + AssetPermissionCodes.RELATION_WRITE + "')")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        long projectId = accessGuard.requireProject();
        relationService.delete(projectId, AssetIds.require(id, "id"));
        return ResponseEntity.noContent().build();
    }
}
