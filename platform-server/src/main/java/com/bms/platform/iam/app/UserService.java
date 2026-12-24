package com.bms.platform.iam.app;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.bms.platform.iam.api.IamErrorCode;
import com.bms.platform.iam.app.view.UserView;
import com.bms.platform.iam.domain.password.PasswordPolicy;
import com.bms.platform.iam.infra.entity.RoleEntity;
import com.bms.platform.iam.infra.entity.UserEntity;
import com.bms.platform.iam.infra.entity.UserRoleEntity;
import com.bms.platform.iam.infra.mapper.AuthSessionMapper;
import com.bms.platform.iam.infra.mapper.RoleMapper;
import com.bms.platform.iam.infra.mapper.UserMapper;
import com.bms.platform.iam.infra.mapper.UserRoleMapper;
import com.bms.platform.iam.infra.security.CurrentActor;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.web.PageParams;
import com.bms.platform.shared.web.PageResult;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 用户管理（M01）。
 *
 * <p>用户是全局目录（一个用户可以拥有多个项目的角色），因此查询不带 project_id；
 * 角色归属在写入时校验必须属于当前项目。
 */
@Service
public class UserService {

    private final UserMapper userMapper;

    private final RoleMapper roleMapper;

    private final UserRoleMapper userRoleMapper;

    private final AuthSessionMapper sessionMapper;

    private final PasswordEncoder passwordEncoder;

    public UserService(UserMapper userMapper, RoleMapper roleMapper, UserRoleMapper userRoleMapper,
            AuthSessionMapper sessionMapper, PasswordEncoder passwordEncoder) {
        this.userMapper = userMapper;
        this.roleMapper = roleMapper;
        this.userRoleMapper = userRoleMapper;
        this.sessionMapper = sessionMapper;
        this.passwordEncoder = passwordEncoder;
    }

    public PageResult<UserView> list(PageParams params, String keyword, Boolean enabled) {
        LambdaQueryWrapper<UserEntity> wrapper = Wrappers.lambdaQuery(UserEntity.class);
        if (keyword != null && !keyword.isBlank()) {
            String like = keyword.trim();
            wrapper.and(w -> w.like(UserEntity::getUsername, like).or().like(UserEntity::getDisplayName, like));
        }
        if (enabled != null) {
            wrapper.eq(UserEntity::getEnabled, enabled);
        }
        applySort(wrapper, params);

        IPage<UserEntity> page = userMapper.selectPage(new Page<>(params.page(), params.size()), wrapper);
        Map<Long, List<Long>> rolesByUser = rolesOf(page.getRecords());
        List<UserView> views = page.getRecords().stream()
                .map(user -> toView(user, rolesByUser.getOrDefault(user.getId(), List.of())))
                .toList();
        return new PageResult<>(views, page.getTotal(), params.page(), params.size());
    }

    public UserView get(long id) {
        UserEntity user = userMapper.selectById(id);
        if (user == null) {
            throw new BizException(IamErrorCode.USER_NOT_FOUND, "用户不存在");
        }
        return toView(user, userRoleMapper.selectRoleIds(id));
    }

    @Transactional
    public UserView create(long projectId, UserCommand command) {
        if (command.password() == null) {
            throw new BizException(IamErrorCode.WEAK_PASSWORD, "创建用户时必须设置密码");
        }
        assertPassword(command.password());
        if (userMapper.selectByUsername(command.username()) != null) {
            throw new BizException(IamErrorCode.USERNAME_EXISTS, "用户名已存在");
        }
        List<Long> roleIds = command.roleIds() == null ? List.of() : command.roleIds();
        assertRolesInProject(projectId, roleIds);

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        UserEntity user = new UserEntity();
        user.setUsername(command.username());
        user.setDisplayName(command.displayName());
        user.setEmail(command.email());
        user.setPhone(command.phone());
        user.setPasswordHash(passwordEncoder.encode(command.password()));
        user.setEnabled(command.enabled() == null || command.enabled());
        user.setFailedLoginCount(0);
        user.setPasswordChangedAt(now);
        user.setCreatedAt(now);
        user.setUpdatedAt(now);
        user.setCreatedBy(CurrentActor.id().isPresent() ? CurrentActor.id().getAsLong() : null);
        user.setUpdatedBy(user.getCreatedBy());
        user.setVersion(0);
        user.setDeleted(false);
        userMapper.insert(user);

        replaceRoles(user.getId(), roleIds);
        return toView(user, roleIds);
    }

    @Transactional
    public UserView update(long projectId, long id, UserCommand command) {
        UserEntity user = userMapper.selectById(id);
        if (user == null) {
            throw new BizException(IamErrorCode.USER_NOT_FOUND, "用户不存在");
        }
        if (command.version() == null || !command.version().equals(user.getVersion())) {
            throw new BizException(IamErrorCode.VERSION_CONFLICT, "用户已被他人修改，请刷新后重试");
        }
        if (!user.getUsername().equalsIgnoreCase(command.username())) {
            UserEntity existing = userMapper.selectByUsername(command.username());
            if (existing != null && !existing.getId().equals(id)) {
                throw new BizException(IamErrorCode.USERNAME_EXISTS, "用户名已存在");
            }
        }
        List<Long> roleIds = command.roleIds() == null ? userRoleMapper.selectRoleIds(id) : command.roleIds();
        assertRolesInProject(projectId, roleIds);

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        user.setUsername(command.username());
        user.setDisplayName(command.displayName());
        user.setEmail(command.email());
        user.setPhone(command.phone());
        if (command.enabled() != null) {
            user.setEnabled(command.enabled());
        }
        if (command.password() != null && !command.password().isBlank()) {
            assertPassword(command.password());
            user.setPasswordHash(passwordEncoder.encode(command.password()));
            user.setPasswordChangedAt(now);
            // 改密后旧会话全部失效
            sessionMapper.revokeAllForUser(id, now, "PASSWORD_CHANGED");
        }
        user.setUpdatedAt(now);
        user.setUpdatedBy(CurrentActor.id().isPresent() ? CurrentActor.id().getAsLong() : null);
        user.setVersion(user.getVersion() + 1);
        userMapper.updateById(user);

        if (command.roleIds() != null) {
            replaceRoles(id, roleIds);
        }
        return toView(user, roleIds);
    }

    @Transactional
    public void delete(long id) {
        UserEntity user = userMapper.selectById(id);
        if (user == null) {
            throw new BizException(IamErrorCode.USER_NOT_FOUND, "用户不存在");
        }
        userMapper.deleteById(id);
        userRoleMapper.deleteByUserId(id);
        sessionMapper.revokeAllForUser(id, OffsetDateTime.now(ZoneOffset.UTC), "USER_DELETED");
    }

    private void replaceRoles(long userId, List<Long> roleIds) {
        userRoleMapper.deleteByUserId(userId);
        Set<Long> distinct = new HashSet<>(roleIds);
        for (Long roleId : distinct) {
            userRoleMapper.insertOne(userId, roleId);
        }
    }

    private void assertRolesInProject(long projectId, List<Long> roleIds) {
        if (roleIds.isEmpty()) {
            return;
        }
        List<RoleEntity> roles = roleMapper.selectBatchIds(roleIds);
        Set<Long> found = new HashSet<>();
        for (RoleEntity role : roles) {
            if (!Long.valueOf(projectId).equals(role.getProjectId())) {
                throw new BizException(IamErrorCode.ROLE_NOT_IN_PROJECT, "角色不属于当前项目");
            }
            found.add(role.getId());
        }
        if (!found.containsAll(roleIds)) {
            throw new BizException(IamErrorCode.ROLE_NOT_IN_PROJECT, "角色不存在或不属于当前项目");
        }
    }

    private void assertPassword(String password) {
        PasswordPolicy.violationOf(password).ifPresent(violation -> {
            throw new BizException(IamErrorCode.WEAK_PASSWORD, violation);
        });
    }

    private void applySort(LambdaQueryWrapper<UserEntity> wrapper, PageParams params) {
        String field = params.sortField();
        if ("username".equalsIgnoreCase(field)) {
            wrapper.orderBy(true, !params.descending(), UserEntity::getUsername);
        } else if ("updatedAt".equalsIgnoreCase(field)) {
            wrapper.orderBy(true, !params.descending(), UserEntity::getUpdatedAt);
        } else {
            wrapper.orderByDesc(UserEntity::getCreatedAt);
        }
    }

    private Map<Long, List<Long>> rolesOf(List<UserEntity> users) {
        if (users.isEmpty()) {
            return Map.of();
        }
        List<Long> userIds = users.stream().map(UserEntity::getId).toList();
        Map<Long, List<Long>> result = new HashMap<>();
        for (UserRoleEntity row : userRoleMapper.selectByUserIds(userIds)) {
            result.computeIfAbsent(row.getUserId(), key -> new ArrayList<>()).add(row.getRoleId());
        }
        return result;
    }

    private UserView toView(UserEntity user, List<Long> roleIds) {
        return new UserView(
                user.getId(),
                user.getUsername(),
                user.getDisplayName(),
                user.getEmail(),
                user.getPhone(),
                Boolean.TRUE.equals(user.getEnabled()),
                List.copyOf(roleIds),
                toInstant(user.getLastLoginAt()),
                toInstant(user.getCreatedAt()),
                toInstant(user.getUpdatedAt()),
                user.getVersion() == null ? 0 : user.getVersion());
    }

    private static Instant toInstant(OffsetDateTime value) {
        return value == null ? null : value.toInstant();
    }
}
