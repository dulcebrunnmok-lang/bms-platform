package com.bms.platform.asset.app;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.bms.platform.asset.api.AssetErrorCode;
import com.bms.platform.asset.api.PointWriteGuard;
import com.bms.platform.asset.infra.entity.PointEntity;
import com.bms.platform.asset.infra.mapper.PointMapper;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.tenant.TenantIgnore;
import org.springframework.stereotype.Component;

/**
 * {@link PointWriteGuard} 实现：writable=false 的点位一律拒绝控制指令（不变量 3）。
 *
 * <p>控制模块可能在没有 X-Project-Id 的线程中调用（后台任务），
 * 因此这里豁免多租户插件并显式过滤 project_id，避免退化为跨项目查询。
 */
@Component
public class DefaultPointWriteGuard implements PointWriteGuard {

    private final PointMapper pointMapper;

    public DefaultPointWriteGuard(PointMapper pointMapper) {
        this.pointMapper = pointMapper;
    }

    @Override
    public void requireWritable(long projectId, long pointId) {
        PointEntity point = TenantIgnore.call(() -> pointMapper.selectOne(Wrappers.lambdaQuery(PointEntity.class)
                .eq(PointEntity::getId, pointId)
                .eq(PointEntity::getProjectId, projectId)));
        if (point == null) {
            throw new BizException(AssetErrorCode.POINT_NOT_FOUND, "点位不存在或无权访问");
        }
        if (!Boolean.TRUE.equals(point.getWritable())) {
            throw new BizException(AssetErrorCode.POINT_NOT_WRITABLE, "点位未开启可写，禁止下发控制指令");
        }
        if (Boolean.FALSE.equals(point.getEnabled())) {
            throw new BizException(AssetErrorCode.POINT_NOT_WRITABLE, "点位已停用，禁止下发控制指令");
        }
    }
}
