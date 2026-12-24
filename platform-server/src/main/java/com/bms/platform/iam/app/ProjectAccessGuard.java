package com.bms.platform.iam.app;

import com.bms.platform.iam.api.DataScopeService;
import com.bms.platform.iam.api.IamErrorCode;
import com.bms.platform.iam.infra.security.CurrentActor;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.tenant.TenantContext;
import org.springframework.stereotype.Service;

/**
 * 项目上下文校验：请求头 {@code X-Project-Id} 必须存在，且当前用户对该项目有数据权限。
 *
 * <p>不满足时返回 403（api-design.md 1.2：没有功能权限或数据权限）。
 */
@Service
public class ProjectAccessGuard {

    private final DataScopeService dataScopeService;

    public ProjectAccessGuard(DataScopeService dataScopeService) {
        this.dataScopeService = dataScopeService;
    }

    /** 校验并返回当前项目 ID。 */
    public long requireCurrentProject() {
        long projectId = TenantContext.requireProjectId();
        long userId = CurrentActor.requireId();
        if (!dataScopeService.canAccessProject(userId, projectId)) {
            throw new BizException(IamErrorCode.PROJECT_FORBIDDEN, "没有该项目的访问权限");
        }
        return projectId;
    }
}
