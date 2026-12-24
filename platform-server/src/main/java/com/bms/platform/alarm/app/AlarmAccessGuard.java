package com.bms.platform.alarm.app;

import com.bms.platform.alarm.infra.security.AlarmActor;
import com.bms.platform.iam.api.DataScopeService;
import com.bms.platform.iam.api.IamErrorCode;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.tenant.TenantContext;
import org.springframework.stereotype.Service;

/**
 * 告警模块的数据权限守门（api-design.md 第 2 节）。
 */
@Service
public class AlarmAccessGuard {

    private final DataScopeService dataScopeService;

    public AlarmAccessGuard(DataScopeService dataScopeService) {
        this.dataScopeService = dataScopeService;
    }

    public long requireProject() {
        long projectId = TenantContext.requireProjectId();
        long userId = AlarmActor.requireId();
        if (!dataScopeService.canAccessProject(userId, projectId)) {
            throw new BizException(IamErrorCode.PROJECT_FORBIDDEN, "没有该项目的访问权限");
        }
        return projectId;
    }

    public long currentUserId() {
        return AlarmActor.requireId();
    }

    public boolean canAccessWholeProject(long userId, long projectId) {
        return dataScopeService.canAccessWholeProject(userId, projectId);
    }

    public boolean canSeeSpace(long userId, long projectId, Long spaceId) {
        return spaceId == null || dataScopeService.isSpaceVisible(userId, projectId, spaceId);
    }
}
