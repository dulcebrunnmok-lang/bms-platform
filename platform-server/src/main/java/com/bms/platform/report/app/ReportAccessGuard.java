package com.bms.platform.report.app;

import com.bms.platform.iam.api.DataScopeService;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.error.CommonErrorCode;
import com.bms.platform.shared.tenant.TenantContext;
import org.springframework.stereotype.Component;

/** 报表访问上下文：项目来自 X-Project-Id，并校验当前用户仍是项目成员。 */
@Component
public class ReportAccessGuard {

    private final DataScopeService dataScopeService;

    public ReportAccessGuard(DataScopeService dataScopeService) {
        this.dataScopeService = dataScopeService;
    }

    public long requireProject() {
        return TenantContext.requireProjectId();
    }

    public long currentUserId() {
        return TenantContext.current().map(TenantContext.Tenant::userId)
                .orElseThrow(() -> new BizException(CommonErrorCode.UNAUTHORIZED, "未登录"));
    }

    public long requireMemberProject() {
        long projectId = requireProject();
        long userId = currentUserId();
        if (!dataScopeService.canAccessProject(userId, projectId)) {
            throw new BizException(CommonErrorCode.FORBIDDEN, "无权访问该项目");
        }
        return projectId;
    }
}
