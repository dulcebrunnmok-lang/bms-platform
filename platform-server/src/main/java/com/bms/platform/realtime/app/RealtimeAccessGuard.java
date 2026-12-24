package com.bms.platform.realtime.app;

import com.bms.platform.asset.api.PointLookup;
import com.bms.platform.asset.api.PointRef;
import com.bms.platform.asset.api.SpaceVisibilityLookup;
import com.bms.platform.iam.api.DataScopeService;
import com.bms.platform.iam.api.IamErrorCode;
import com.bms.platform.realtime.infra.security.RealtimeActor;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.tenant.TenantContext;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * 实时与历史查询的数据权限守门（api-design.md 第 2 节）：
 * 项目上下文 + 角色数据权限（项目 + 空间子树）。
 */
@Service
public class RealtimeAccessGuard {

    private final DataScopeService dataScopeService;

    private final SpaceVisibilityLookup spaceVisibilityLookup;

    private final PointLookup pointLookup;

    public RealtimeAccessGuard(DataScopeService dataScopeService, SpaceVisibilityLookup spaceVisibilityLookup,
            PointLookup pointLookup) {
        this.dataScopeService = dataScopeService;
        this.spaceVisibilityLookup = spaceVisibilityLookup;
        this.pointLookup = pointLookup;
    }

    /** 校验并返回当前项目 ID（缺失返回 400，无权返回 403）。 */
    public long requireProject() {
        long projectId = TenantContext.requireProjectId();
        long userId = RealtimeActor.requireId();
        if (!dataScopeService.canAccessProject(userId, projectId)) {
            throw new BizException(IamErrorCode.PROJECT_FORBIDDEN, "没有该项目的访问权限");
        }
        return projectId;
    }

    public long currentUserId() {
        return RealtimeActor.requireId();
    }

    /**
     * 过滤出当前用户可见的点位：不存在的点位、无权访问空间下的点位都不返回
     * （realtime.yaml：无权访问的点位不返回）。
     */
    public List<PointRef> accessiblePoints(long projectId, List<Long> pointIds) {
        return accessiblePoints(projectId, currentUserId(), pointIds);
    }

    /**
     * 指定用户可见的点位。WebSocket 的 CONNECT 阶段已确定用户与项目，
     * 后续消息线程没有 SecurityContext，因此需要显式传入用户。
     */
    public List<PointRef> accessiblePoints(long projectId, long userId, List<Long> pointIds) {
        List<PointRef> points = pointLookup.findByIds(projectId, pointIds);
        if (points.isEmpty() || dataScopeService.canAccessWholeProject(userId, projectId)) {
            return points;
        }
        Set<Long> visibleSpaceIds = new HashSet<>(spaceVisibilityLookup.visibleSpaceIds(projectId));
        if (visibleSpaceIds.isEmpty()) {
            return List.of();
        }
        return points.stream()
                .filter(point -> point.spaceId() != null && visibleSpaceIds.contains(point.spaceId()))
                .toList();
    }
}
