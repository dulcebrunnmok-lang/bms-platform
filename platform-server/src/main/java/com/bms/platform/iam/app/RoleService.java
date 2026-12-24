package com.bms.platform.iam.app;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.bms.platform.iam.api.DataScope;
import com.bms.platform.iam.api.IamErrorCode;
import com.bms.platform.iam.app.view.RoleView;
import com.bms.platform.iam.infra.entity.RoleDataScopeEntity;
import com.bms.platform.iam.infra.entity.RoleEntity;
import com.bms.platform.iam.infra.entity.RolePermissionEntity;
import com.bms.platform.iam.infra.mapper.PermissionMapper;
import com.bms.platform.iam.infra.mapper.RoleDataScopeMapper;
import com.bms.platform.iam.infra.mapper.RoleMapper;
import com.bms.platform.iam.infra.mapper.RolePermissionMapper;
import com.bms.platform.iam.infra.mapper.UserRoleMapper;
import com.bms.platform.iam.infra.security.CurrentActor;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.web.PageParams;
import com.bms.platform.shared.web.PageResult;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 角色管理：角色、角色权限码、数据权限（项目 + 空间子树）。
 *
 * <p>角色是项目级实体，所有 SQL 都显式带 {@code project_id}，跨项目访问返回 404。
 */
@Service
public class RoleService {

    private final RoleMapper roleMapper;

    private final RolePermissionMapper rolePermissionMapper;

    private final RoleDataScopeMapper roleDataScopeMapper;

    private final UserRoleMapper userRoleMapper;

    private final PermissionMapper permissionMapper;

    public RoleService(RoleMapper roleMapper, RolePermissionMapper rolePermissionMapper,
            RoleDataScopeMapper roleDataScopeMapper, UserRoleMapper userRoleMapper,
            PermissionMapper permissionMapper) {
        this.roleMapper = roleMapper;
        this.rolePermissionMapper = rolePermissionMapper;
        this.roleDataScopeMapper = roleDataScopeMapper;
        this.userRoleMapper = userRoleMapper;
        this.permissionMapper = permissionMapper;
    }

    public PageResult<RoleView> list(long projectId, PageParams params) {
        LambdaQueryWrapper<RoleEntity> wrapper = Wrappers.lambdaQuery(RoleEntity.class)
                .eq(RoleEntity::getProjectId, projectId)
                .orderByAsc(RoleEntity::getCode);
        IPage<RoleEntity> page = roleMapper.selectPage(new Page<>(params.page(), params.size()), wrapper);
        Map<Long, List<String>> codes = codesOf(page.getRecords());
        Map<Long, List<DataScope>> scopes = scopesOf(page.getRecords());
        List<RoleView> views = page.getRecords().stream()
                .map(role -> toView(role, codes.getOrDefault(role.getId(), List.of()),
                        scopes.getOrDefault(role.getId(), List.of())))
                .toList();
        return new PageResult<>(views, page.getTotal(), params.page(), params.size());
    }

    public RoleView get(long projectId, long id) {
        RoleEntity role = requireRole(projectId, id);
        return toView(role, rolePermissionMapper.selectCodesByRoleId(id), scopesOf(id));
    }

    @Transactional
    public RoleView create(long projectId, RoleCommand command) {
        assertCodeAvailable(projectId, command.code(), null);
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        Long actorId = CurrentActor.id().isPresent() ? CurrentActor.id().getAsLong() : null;

        RoleEntity role = new RoleEntity();
        role.setProjectId(projectId);
        role.setCode(command.code());
        role.setName(command.name());
        role.setDescription(command.description());
        role.setCreatedAt(now);
        role.setUpdatedAt(now);
        role.setCreatedBy(actorId);
        role.setUpdatedBy(actorId);
        role.setVersion(0);
        role.setDeleted(false);
        roleMapper.insert(role);
        return toView(role, List.of(), List.of());
    }

    @Transactional
    public RoleView update(long projectId, long id, RoleCommand command) {
        RoleEntity role = requireRole(projectId, id);
        if (command.version() == null || !command.version().equals(role.getVersion())) {
            throw new BizException(IamErrorCode.VERSION_CONFLICT, "角色已被他人修改，请刷新后重试");
        }
        if (!role.getCode().equals(command.code())) {
            assertCodeAvailable(projectId, command.code(), id);
        }
        role.setCode(command.code());
        role.setName(command.name());
        role.setDescription(command.description());
        role.setUpdatedAt(OffsetDateTime.now(ZoneOffset.UTC));
        role.setUpdatedBy(CurrentActor.id().isPresent() ? CurrentActor.id().getAsLong() : null);
        role.setVersion(role.getVersion() + 1);
        roleMapper.updateById(role);
        return toView(role, rolePermissionMapper.selectCodesByRoleId(id), scopesOf(id));
    }

    @Transactional
    public void delete(long projectId, long id) {
        RoleEntity role = requireRole(projectId, id);
        if (userRoleMapper.countByRoleId(id) > 0) {
            throw new BizException(IamErrorCode.ROLE_IN_USE, "角色仍被用户使用，不能删除");
        }
        roleMapper.deleteById(role.getId());
        rolePermissionMapper.deleteByRoleId(id);
        roleDataScopeMapper.deleteByRoleId(id);
    }

    /** PUT /roles/{id}/permissions：整体替换权限码。 */
    @Transactional
    public RoleView setPermissions(long projectId, long id, List<String> permissionCodes) {
        RoleEntity role = requireRole(projectId, id);
        Set<String> requested = new LinkedHashSet<>(permissionCodes);
        if (!requested.isEmpty()) {
            List<String> existing = permissionMapper.selectExistingCodes(requested);
            if (existing.size() != requested.size()) {
                List<String> unknown = requested.stream().filter(code -> !existing.contains(code)).toList();
                throw new BizException(IamErrorCode.UNKNOWN_PERMISSION, "权限码不存在：" + String.join(", ", unknown));
            }
        }
        rolePermissionMapper.deleteByRoleId(id);
        for (String code : requested) {
            rolePermissionMapper.insertOne(id, code);
        }
        return toView(role, List.copyOf(requested), scopesOf(id));
    }

    /** PUT /roles/{id}/data-scopes：整体替换数据权限（项目 + 空间子树）。 */
    @Transactional
    public RoleView setDataScopes(long projectId, long id, List<DataScope> scopes) {
        RoleEntity role = requireRole(projectId, id);
        for (DataScope scope : scopes) {
            if (scope.projectId() != projectId) {
                throw new BizException(IamErrorCode.INVALID_DATA_SCOPE, "数据权限的项目必须是角色所属项目");
            }
        }
        roleDataScopeMapper.deleteByRoleId(id);
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        Set<String> dedupe = new LinkedHashSet<>();
        for (DataScope scope : scopes) {
            String key = scope.projectId() + ":" + scope.spaceId();
            if (!dedupe.add(key)) {
                throw new BizException(IamErrorCode.INVALID_DATA_SCOPE, "数据权限存在重复项");
            }
            RoleDataScopeEntity entity = new RoleDataScopeEntity();
            entity.setProjectId(scope.projectId());
            entity.setRoleId(id);
            entity.setSpaceId(scope.spaceId());
            entity.setCreatedAt(now);
            roleDataScopeMapper.insert(entity);
        }
        return toView(role, rolePermissionMapper.selectCodesByRoleId(id), scopes);
    }

    private RoleEntity requireRole(long projectId, long id) {
        RoleEntity role = roleMapper.selectOne(Wrappers.lambdaQuery(RoleEntity.class)
                .eq(RoleEntity::getId, id)
                .eq(RoleEntity::getProjectId, projectId));
        if (role == null) {
            throw new BizException(IamErrorCode.ROLE_NOT_FOUND, "角色不存在或无权访问");
        }
        return role;
    }

    private void assertCodeAvailable(long projectId, String code, Long excludeId) {
        RoleEntity existing = roleMapper.selectOne(Wrappers.lambdaQuery(RoleEntity.class)
                .eq(RoleEntity::getProjectId, projectId)
                .eq(RoleEntity::getCode, code));
        if (existing != null && !existing.getId().equals(excludeId)) {
            throw new BizException(IamErrorCode.ROLE_CODE_EXISTS, "角色编码已存在");
        }
    }

    private Map<Long, List<String>> codesOf(List<RoleEntity> roles) {
        if (roles.isEmpty()) {
            return Map.of();
        }
        List<Long> roleIds = roles.stream().map(RoleEntity::getId).toList();
        Map<Long, List<String>> result = new HashMap<>();
        for (RolePermissionEntity row : rolePermissionMapper.selectByRoleIds(roleIds)) {
            result.computeIfAbsent(row.getRoleId(), key -> new ArrayList<>()).add(row.getPermissionCode());
        }
        return result;
    }

    private Map<Long, List<DataScope>> scopesOf(List<RoleEntity> roles) {
        if (roles.isEmpty()) {
            return Map.of();
        }
        List<Long> roleIds = roles.stream().map(RoleEntity::getId).toList();
        Map<Long, List<DataScope>> result = new HashMap<>();
        for (RoleDataScopeEntity row : roleDataScopeMapper.selectByRoleIds(roleIds)) {
            result.computeIfAbsent(row.getRoleId(), key -> new ArrayList<>())
                    .add(new DataScope(row.getProjectId(), row.getSpaceId()));
        }
        return result;
    }

    private List<DataScope> scopesOf(long roleId) {
        List<RoleDataScopeEntity> rows = roleDataScopeMapper.selectByRoleIds(List.of(roleId));
        return rows.stream().map(row -> new DataScope(row.getProjectId(), row.getSpaceId())).toList();
    }

    private RoleView toView(RoleEntity role, List<String> codes, List<DataScope> scopes) {
        return new RoleView(
                role.getId(),
                role.getCode(),
                role.getName(),
                role.getDescription(),
                List.copyOf(codes),
                List.copyOf(scopes),
                role.getVersion() == null ? 0 : role.getVersion());
    }
}
