package com.bms.platform.iam.app;

import com.bms.platform.iam.api.DataScopeService;
import com.bms.platform.iam.api.ProjectInfo;
import com.bms.platform.iam.api.ProjectInfoProvider;
import com.bms.platform.iam.app.view.CurrentUserView;
import com.bms.platform.iam.infra.entity.UserEntity;
import com.bms.platform.iam.infra.mapper.RolePermissionMapper;
import com.bms.platform.iam.infra.mapper.UserMapper;
import com.bms.platform.iam.infra.security.CurrentActor;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.error.CommonErrorCode;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * 当前用户信息（GET /me）：用户、权限码、可访问的项目。
 */
@Service
public class CurrentUserService {

    private final UserMapper userMapper;

    private final RolePermissionMapper rolePermissionMapper;

    private final DataScopeService dataScopeService;

    private final ObjectProvider<ProjectInfoProvider> projectInfoProvider;

    public CurrentUserService(UserMapper userMapper, RolePermissionMapper rolePermissionMapper,
            DataScopeService dataScopeService, ObjectProvider<ProjectInfoProvider> projectInfoProvider) {
        this.userMapper = userMapper;
        this.rolePermissionMapper = rolePermissionMapper;
        this.dataScopeService = dataScopeService;
        this.projectInfoProvider = projectInfoProvider;
    }

    public CurrentUserView current() {
        long userId = CurrentActor.requireId();
        UserEntity user = userMapper.selectById(userId);
        if (user == null) {
            throw new BizException(CommonErrorCode.UNAUTHORIZED, "用户不存在或已被删除");
        }
        List<String> permissions = rolePermissionMapper.selectCodesByUserId(userId);
        List<ProjectInfo> projects = dataScopeService.accessibleProjectIds(userId).stream()
                .sorted()
                .map(this::resolveProject)
                .toList();
        return new CurrentUserView(user.getId(), user.getUsername(), user.getDisplayName(), permissions, projects);
    }

    /** M02 未实现 ProjectInfoProvider 时，退回用项目 ID 占位展示。 */
    private ProjectInfo resolveProject(long projectId) {
        ProjectInfoProvider provider = projectInfoProvider.getIfAvailable();
        Optional<ProjectInfo> info = provider == null ? Optional.empty() : provider.find(projectId);
        return info.orElseGet(() -> new ProjectInfo(projectId, String.valueOf(projectId), String.valueOf(projectId)));
    }
}
