package com.bms.platform.iam.web;

import com.bms.platform.iam.api.PermissionCodes;
import com.bms.platform.iam.app.ProjectAccessGuard;
import com.bms.platform.iam.app.UserCommand;
import com.bms.platform.iam.app.UserService;
import com.bms.platform.iam.app.audit.Audited;
import com.bms.platform.iam.app.view.UserView;
import com.bms.platform.iam.web.dto.UserResponse;
import com.bms.platform.iam.web.dto.UserUpsertRequest;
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
 * 用户管理（M01）：CRUD /users。
 */
@RestController
@RequestMapping("/api/v1/users")
public class UserController {

    private final UserService userService;

    private final ProjectAccessGuard projectAccessGuard;

    private final IamWebMapper mapper;

    public UserController(UserService userService, ProjectAccessGuard projectAccessGuard, IamWebMapper mapper) {
        this.userService = userService;
        this.projectAccessGuard = projectAccessGuard;
        this.mapper = mapper;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + PermissionCodes.USER_READ + "')")
    public PageResult<UserResponse> list(@RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Boolean enabled) {
        projectAccessGuard.requireCurrentProject();
        PageParams params = PageParams.of(page, size, sort);
        PageResult<UserView> result = userService.list(params, keyword, enabled);
        List<UserResponse> items = result.items().stream().map(mapper::toResponse).toList();
        return new PageResult<>(items, result.total(), result.page(), result.size());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + PermissionCodes.USER_READ + "')")
    public UserResponse get(@PathVariable String id) {
        projectAccessGuard.requireCurrentProject();
        return mapper.toResponse(userService.get(IamIds.require(id, "id")));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('" + PermissionCodes.USER_WRITE + "')")
    @Audited(action = "iam:user:create")
    public ResponseEntity<UserResponse> create(@Valid @RequestBody UserUpsertRequest request) {
        long projectId = projectAccessGuard.requireCurrentProject();
        UserView view = userService.create(projectId, toCommand(request));
        return ResponseEntity.status(HttpStatus.CREATED).body(mapper.toResponse(view));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('" + PermissionCodes.USER_WRITE + "')")
    @Audited(action = "iam:user:update")
    public UserResponse update(@PathVariable String id, @Valid @RequestBody UserUpsertRequest request) {
        long projectId = projectAccessGuard.requireCurrentProject();
        return mapper.toResponse(userService.update(projectId, IamIds.require(id, "id"), toCommand(request)));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('" + PermissionCodes.USER_WRITE + "')")
    @Audited(action = "iam:user:delete")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        projectAccessGuard.requireCurrentProject();
        userService.delete(IamIds.require(id, "id"));
        return ResponseEntity.noContent().build();
    }

    private static UserCommand toCommand(UserUpsertRequest request) {
        return new UserCommand(request.username(), request.displayName(), request.email(), request.phone(),
                request.password(), request.enabled(), IamIds.parseList(request.roleIds(), "roleIds"),
                request.version());
    }
}
