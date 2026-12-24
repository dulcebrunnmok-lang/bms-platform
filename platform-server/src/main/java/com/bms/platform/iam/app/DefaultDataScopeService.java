package com.bms.platform.iam.app;

import com.bms.platform.iam.api.DataScope;
import com.bms.platform.iam.api.DataScopeService;
import com.bms.platform.iam.api.SpacePathLookup;
import com.bms.platform.iam.infra.entity.RoleDataScopeEntity;
import com.bms.platform.iam.infra.entity.RoleEntity;
import com.bms.platform.iam.infra.mapper.RoleDataScopeMapper;
import com.bms.platform.iam.infra.mapper.RoleMapper;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * 数据权限实现：角色 → 项目 + 空间子树（api-design.md 第 2 节）。
 *
 * <p>空间子树依赖 {@link SpacePathLookup}（M02 实现）。M02 落地前没有该 Bean，
 * 子树判断退化为“只允许精确匹配的根节点”，不会放大权限。
 */
@Service
public class DefaultDataScopeService implements DataScopeService {

    private final RoleMapper roleMapper;

    private final RoleDataScopeMapper roleDataScopeMapper;

    private final ObjectProvider<SpacePathLookup> spacePathLookup;

    public DefaultDataScopeService(RoleMapper roleMapper, RoleDataScopeMapper roleDataScopeMapper,
            ObjectProvider<SpacePathLookup> spacePathLookup) {
        this.roleMapper = roleMapper;
        this.roleDataScopeMapper = roleDataScopeMapper;
        this.spacePathLookup = spacePathLookup;
    }

    @Override
    public Set<Long> accessibleProjectIds(long userId) {
        return roleMapper.selectRolesOfUser(userId).stream()
                .map(RoleEntity::getProjectId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    @Override
    public boolean canAccessProject(long userId, long projectId) {
        return accessibleProjectIds(userId).contains(projectId);
    }

    @Override
    public boolean canAccessWholeProject(long userId, long projectId) {
        return scopesOfUserInProject(userId, projectId).stream().anyMatch(scope -> scope.spaceId() == null);
    }

    @Override
    public Set<Long> visibleSpaceRoots(long userId, long projectId) {
        return scopesOfUserInProject(userId, projectId).stream()
                .map(DataScope::spaceId)
                .filter(spaceId -> spaceId != null)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    @Override
    public boolean isSpaceVisible(long userId, long projectId, long spaceId) {
        List<DataScope> scopes = scopesOfUserInProject(userId, projectId);
        if (scopes.stream().anyMatch(scope -> scope.spaceId() == null)) {
            return true;
        }
        Set<Long> roots = scopes.stream()
                .map(DataScope::spaceId)
                .filter(root -> root != null)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (roots.isEmpty()) {
            return false;
        }
        if (roots.contains(spaceId)) {
            return true;
        }
        SpacePathLookup lookup = spacePathLookup.getIfAvailable();
        if (lookup == null) {
            return false;
        }
        Optional<String> path = lookup.pathOf(projectId, spaceId);
        if (path.isEmpty()) {
            return false;
        }
        for (Long root : roots) {
            Optional<String> rootPath = lookup.pathOf(projectId, root);
            if (rootPath.isPresent() && path.get().startsWith(rootPath.get())) {
                return true;
            }
        }
        return false;
    }

    private List<DataScope> scopesOfUserInProject(long userId, long projectId) {
        List<Long> roleIds = roleMapper.selectRolesOfUser(userId).stream()
                .filter(role -> role.getProjectId() != null && role.getProjectId() == projectId)
                .map(RoleEntity::getId)
                .toList();
        if (roleIds.isEmpty()) {
            return List.of();
        }
        return roleDataScopeMapper.selectByRoleIds(roleIds).stream()
                .map(DefaultDataScopeService::toScope)
                .toList();
    }

    private static DataScope toScope(RoleDataScopeEntity entity) {
        return new DataScope(entity.getProjectId(), entity.getSpaceId());
    }
}
