package com.bms.platform.strategy.app;

import com.bms.platform.iam.api.DataScopeService;
import com.bms.platform.iam.api.IamErrorCode;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.tenant.TenantContext;
import com.bms.platform.strategy.infra.security.StrategyActor;
import org.springframework.stereotype.Service;

/**
 * 策略联动的数据权限守门。
 */
@Service
public class StrategyAccessGuard {

    private final DataScopeService dataScopeService;

    public StrategyAccessGuard(DataScopeService dataScopeService) {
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
        return StrategyActor.requireId();
    }
}
