package com.bms.platform.energy.app;

import com.bms.platform.iam.api.DataScopeService;
import com.bms.platform.iam.api.IamErrorCode;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.tenant.TenantContext;
import org.springframework.stereotype.Service;

/**
 * 能耗模块的数据权限守门。
 */
@Service
public class EnergyAccessGuard {

    private final DataScopeService dataScopeService;

    public EnergyAccessGuard(DataScopeService dataScopeService) {
        this.dataScopeService = dataScopeService;
    }

    public long requireProject() {
        long projectId = TenantContext.requireProjectId();
        long userId = currentUserId();
        if (!dataScopeService.canAccessProject(userId, projectId)) {
            throw new BizException(IamErrorCode.PROJECT_FORBIDDEN, "没有该项目的访问权限");
        }
        return projectId;
    }

    public long currentUserId() {
        return com.bms.platform.energy.infra.security.EnergyActor.requireId();
    }
}
