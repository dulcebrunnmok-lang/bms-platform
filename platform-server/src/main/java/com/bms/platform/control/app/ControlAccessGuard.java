package com.bms.platform.control.app;

import com.bms.platform.control.infra.security.ControlActor;
import com.bms.platform.iam.api.DataScopeService;
import com.bms.platform.iam.api.IamErrorCode;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.tenant.TenantContext;
import org.springframework.stereotype.Service;

/**
 * 控制模块的数据权限守门（api-design.md 第 2 节）：
 * 项目上下文 + 角色数据权限（项目 + 空间子树）。
 */
@Service
public class ControlAccessGuard {

    private final DataScopeService dataScopeService;

    public ControlAccessGuard(DataScopeService dataScopeService) {
        this.dataScopeService = dataScopeService;
    }

    /** 校验并返回当前项目 ID（缺失返回 400，无权返回 403）。 */
    public long requireProject() {
        long projectId = TenantContext.requireProjectId();
        long userId = ControlActor.requireId();
        if (!dataScopeService.canAccessProject(userId, projectId)) {
            throw new BizException(IamErrorCode.PROJECT_FORBIDDEN, "没有该项目的访问权限");
        }
        return projectId;
    }

    public long currentUserId() {
        return ControlActor.requireId();
    }

    /** 点位是否在用户的数据权限范围内（control-safety.md 第 4 节第 4 步）。 */
    public boolean canControlPoint(long userId, long projectId, Long spaceId) {
        if (dataScopeService.canAccessWholeProject(userId, projectId)) {
            return true;
        }
        return spaceId != null && dataScopeService.isSpaceVisible(userId, projectId, spaceId);
    }
}
