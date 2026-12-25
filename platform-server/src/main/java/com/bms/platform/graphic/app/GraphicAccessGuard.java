package com.bms.platform.graphic.app;

import com.bms.platform.iam.api.DataScopeService;
import com.bms.platform.iam.api.IamErrorCode;
import com.bms.platform.graphic.infra.security.GraphicActor;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.tenant.TenantContext;
import org.springframework.stereotype.Service;

/**
 * 组态模块的数据权限守门。
 */
@Service
public class GraphicAccessGuard {

    private final DataScopeService dataScopeService;

    public GraphicAccessGuard(DataScopeService dataScopeService) {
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
        return GraphicActor.requireId();
    }
}
