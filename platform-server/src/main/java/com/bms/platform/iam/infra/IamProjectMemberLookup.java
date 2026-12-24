package com.bms.platform.iam.infra;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.bms.platform.iam.api.ProjectMemberLookup;
import com.bms.platform.iam.infra.entity.RoleDataScopeEntity;
import com.bms.platform.iam.infra.entity.UserEntity;
import com.bms.platform.iam.infra.mapper.RoleDataScopeMapper;
import com.bms.platform.iam.infra.mapper.UserMapper;
import com.bms.platform.iam.infra.mapper.UserRoleMapper;
import com.bms.platform.shared.tenant.TenantIgnore;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * {@link ProjectMemberLookup} 的 IAM 实现：角色数据权限绑定到项目 → 角色成员。
 */
@Service
public class IamProjectMemberLookup implements ProjectMemberLookup {

    private final RoleDataScopeMapper roleDataScopeMapper;

    private final UserRoleMapper userRoleMapper;

    private final UserMapper userMapper;

    public IamProjectMemberLookup(RoleDataScopeMapper roleDataScopeMapper, UserRoleMapper userRoleMapper,
            UserMapper userMapper) {
        this.roleDataScopeMapper = roleDataScopeMapper;
        this.userRoleMapper = userRoleMapper;
        this.userMapper = userMapper;
    }

    @Override
    public List<Long> userIds(long projectId) {
        return TenantIgnore.call(() -> {
            List<RoleDataScopeEntity> scopes = roleDataScopeMapper.selectList(
                    Wrappers.lambdaQuery(RoleDataScopeEntity.class)
                            .eq(RoleDataScopeEntity::getProjectId, projectId));
            if (scopes.isEmpty()) {
                return List.<Long>of();
            }
            Set<Long> roleIds = new LinkedHashSet<>();
            for (RoleDataScopeEntity scope : scopes) {
                roleIds.add(scope.getRoleId());
            }
            List<Long> bindings = userRoleMapper.selectUserIdsByRoleIds(roleIds);
            if (bindings.isEmpty()) {
                return List.<Long>of();
            }
            Set<Long> userIds = new LinkedHashSet<>(bindings);
            List<UserEntity> users = userMapper.selectList(Wrappers.lambdaQuery(UserEntity.class)
                    .in(UserEntity::getId, userIds)
                    .eq(UserEntity::getEnabled, true)
                    .eq(UserEntity::getDeleted, false));
            return users.stream().map(UserEntity::getId).toList();
        });
    }
}
