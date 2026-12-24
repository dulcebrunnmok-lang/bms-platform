package com.bms.platform.asset.app;

import com.bms.platform.asset.api.AssetErrorCode;
import com.bms.platform.asset.infra.security.AssetActor;
import com.bms.platform.iam.api.DataScopeService;
import com.bms.platform.iam.api.IamErrorCode;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.tenant.TenantContext;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * 资产模块的数据权限守门：项目上下文 + 角色数据权限（api-design.md 第 2 节）。
 *
 * <p>只能引用 IAM 的 {@code api} 包（dev-conventions 2.1-1），因此不依赖 IAM 的 ProjectAccessGuard。
 */
@Service
public class AssetAccessGuard {

    private final DataScopeService dataScopeService;

    public AssetAccessGuard(DataScopeService dataScopeService) {
        this.dataScopeService = dataScopeService;
    }

    /** 校验并返回当前项目 ID（缺失返回 400，无权返回 403）。 */
    public long requireProject() {
        long projectId = TenantContext.requireProjectId();
        long userId = AssetActor.requireId();
        if (!dataScopeService.canAccessProject(userId, projectId)) {
            throw new BizException(IamErrorCode.PROJECT_FORBIDDEN, "没有该项目的访问权限");
        }
        return projectId;
    }

    public long currentUserId() {
        return AssetActor.requireId();
    }

    /** 是否拥有整个项目的数据权限（角色未限定空间）。 */
    public boolean hasWholeProject(long projectId) {
        return dataScopeService.canAccessWholeProject(currentUserId(), projectId);
    }

    /** 用户在该项目可见的空间子树根节点。 */
    public Set<Long> visibleSpaceRoots(long projectId) {
        return dataScopeService.visibleSpaceRoots(currentUserId(), projectId);
    }

    public boolean isSpaceVisible(long projectId, long spaceId) {
        return dataScopeService.isSpaceVisible(currentUserId(), projectId, spaceId);
    }

    /** 不可见时返回 404，不暴露空间是否存在（api-design.md 1.2）。 */
    public void requireSpaceVisible(long projectId, long spaceId) {
        if (!isSpaceVisible(projectId, spaceId)) {
            throw new BizException(AssetErrorCode.SPACE_NOT_FOUND, "空间不存在或无权访问");
        }
    }
}
