package com.bms.platform.iam.web;

import com.bms.platform.iam.api.DataScope;
import com.bms.platform.iam.api.PermissionCodes;
import com.bms.platform.iam.app.ProjectAccessGuard;
import com.bms.platform.iam.app.RoleCommand;
import com.bms.platform.iam.app.RoleService;
import com.bms.platform.iam.app.audit.Audited;
import com.bms.platform.iam.app.view.RoleView;
import com.bms.platform.iam.web.dto.RoleResponse;
import com.bms.platform.iam.web.dto.RoleUpsertRequest;
import com.bms.platform.iam.web.dto.SetDataScopesRequest;
import com.bms.platform.iam.web.dto.SetPermissionsRequest;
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
 * 角色管理（M01）：CRUD /roles、角色权限码与数据权限。
 */
@RestController
@RequestMapping("/api/v1/roles")
public class RoleController {

    private final RoleService roleService;

    private final ProjectAccessGuard projectAccessGuard;

    private final IamWebMapper mapper;

    public RoleController(RoleService roleService, ProjectAccessGuard projectAccessGuard, IamWebMapper mapper) {
        this.roleService = roleService;
        this.projectAccessGuard = projectAccessGuard;
        this.mapper = mapper;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + PermissionCodes.ROLE_READ + "')")
    public PageResult<RoleResponse> list(@RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String sort) {
        long projectId = projectAccessGuard.requireCurrentProject();
        PageResult<RoleView> result = roleService.list(projectId, PageParams.of(page, size, sort));
        List<RoleResponse> items = result.items().stream().map(mapper::toResponse).toList();
        return new PageResult<>(items, result.total(), result.page(), result.size());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + PermissionCodes.ROLE_READ + "')")
    public RoleResponse get(@PathVariable String id) {
        long projectId = projectAccessGuard.requireCurrentProject();
        return mapper.toResponse(roleService.get(projectId, IamIds.require(id, "id")));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('" + PermissionCodes.ROLE_WRITE + "')")
    @Audited(action = "iam:role:create")
    public ResponseEntity<RoleResponse> create(@Valid @RequestBody RoleUpsertRequest request) {
        long projectId = projectAccessGuard.requireCurrentProject();
        RoleView view = roleService.create(projectId, toCommand(request));
        return ResponseEntity.status(HttpStatus.CREATED).body(mapper.toResponse(view));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('" + PermissionCodes.ROLE_WRITE + "')")
    @Audited(action = "iam:role:update")
    public RoleResponse update(@PathVariable String id, @Valid @RequestBody RoleUpsertRequest request) {
        long projectId = projectAccessGuard.requireCurrentProject();
        return mapper.toResponse(roleService.update(projectId, IamIds.require(id, "id"), toCommand(request)));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('" + PermissionCodes.ROLE_WRITE + "')")
    @Audited(action = "iam:role:delete")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        long projectId = projectAccessGuard.requireCurrentProject();
        roleService.delete(projectId, IamIds.require(id, "id"));
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/{id}/permissions")
    @PreAuthorize("hasAuthority('" + PermissionCodes.ROLE_WRITE + "')")
    @Audited(action = "iam:role:set-permissions")
    public RoleResponse setPermissions(@PathVariable String id, @Valid @RequestBody SetPermissionsRequest request) {
        long projectId = projectAccessGuard.requireCurrentProject();
        return mapper.toResponse(roleService.setPermissions(projectId, IamIds.require(id, "id"),
                request.permissionCodes()));
    }

    @PutMapping("/{id}/data-scopes")
    @PreAuthorize("hasAuthority('" + PermissionCodes.ROLE_WRITE + "')")
    @Audited(action = "iam:role:set-data-scopes")
    public RoleResponse setDataScopes(@PathVariable String id, @Valid @RequestBody SetDataScopesRequest request) {
        long projectId = projectAccessGuard.requireCurrentProject();
        List<DataScope> scopes = request.scopes().stream()
                .map(scope -> new DataScope(IamIds.require(scope.projectId(), "projectId"),
                        IamIds.parseNullable(scope.spaceId(), "spaceId")))
                .toList();
        return mapper.toResponse(roleService.setDataScopes(projectId, IamIds.require(id, "id"), scopes));
    }

    private static RoleCommand toCommand(RoleUpsertRequest request) {
        return new RoleCommand(request.code(), request.name(), request.description(), request.version());
    }
}
