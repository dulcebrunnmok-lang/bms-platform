package com.bms.platform.asset.infra;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.bms.platform.asset.api.PointLookup;
import com.bms.platform.asset.api.PointRef;
import com.bms.platform.asset.infra.entity.PointEntity;
import com.bms.platform.asset.infra.mapper.PointMapper;
import java.util.Collection;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * 点位基础信息查询实现（M05 实时与历史查询）。
 *
 * <p>只查询时序查询需要的 4 列，避免把点位全部字段拉进大列表请求。
 */
@Service
public class AssetPointLookup implements PointLookup {

    private final PointMapper pointMapper;

    public AssetPointLookup(PointMapper pointMapper) {
        this.pointMapper = pointMapper;
    }

    @Override
    public List<PointRef> findByIds(long projectId, Collection<Long> pointIds) {
        if (pointIds.isEmpty()) {
            return List.of();
        }
        return pointMapper.selectList(Wrappers.lambdaQuery(PointEntity.class)
                        .eq(PointEntity::getProjectId, projectId)
                        .in(PointEntity::getId, pointIds)
                        .select(PointEntity::getId, PointEntity::getSpaceId, PointEntity::getValueType,
                                PointEntity::getUnit))
                .stream()
                .map(entity -> new PointRef(entity.getId(), entity.getSpaceId(),
                        entity.getValueType() == null ? null : entity.getValueType().name(), entity.getUnit()))
                .toList();
    }

    @Override
    public List<PointRef> findBySemanticKeys(long projectId, Collection<String> semanticKeys) {
        if (semanticKeys == null || semanticKeys.isEmpty()) {
            return List.of();
        }
        return pointMapper.selectList(Wrappers.lambdaQuery(PointEntity.class)
                        .eq(PointEntity::getProjectId, projectId)
                        .eq(PointEntity::getDeleted, false)
                        .in(PointEntity::getSemanticKey, semanticKeys)
                        .select(PointEntity::getId, PointEntity::getSpaceId, PointEntity::getValueType,
                                PointEntity::getUnit))
                .stream()
                .map(entity -> new PointRef(entity.getId(), entity.getSpaceId(),
                        entity.getValueType() == null ? null : entity.getValueType().name(), entity.getUnit()))
                .toList();
    }
}
