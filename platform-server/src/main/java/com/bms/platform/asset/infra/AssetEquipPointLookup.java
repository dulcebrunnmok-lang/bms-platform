package com.bms.platform.asset.infra;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.bms.platform.asset.api.EquipPointLookup;
import com.bms.platform.asset.api.EquipPointRef;
import com.bms.platform.asset.api.EquipmentRef;
import com.bms.platform.asset.infra.entity.EquipmentEntity;
import com.bms.platform.asset.infra.entity.PointEntity;
import com.bms.platform.asset.infra.mapper.EquipmentMapper;
import com.bms.platform.asset.infra.mapper.PointMapper;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * {@link EquipPointLookup} 的 M02 实现：组态模板画面按设备解析语义键（domain-model 9.4）。
 *
 * <p>只查询解析需要的列，避免把点位全字段拉进画面运行时请求。
 */
@Service
public class AssetEquipPointLookup implements EquipPointLookup {

    private final EquipmentMapper equipmentMapper;

    private final PointMapper pointMapper;

    public AssetEquipPointLookup(EquipmentMapper equipmentMapper, PointMapper pointMapper) {
        this.equipmentMapper = equipmentMapper;
        this.pointMapper = pointMapper;
    }

    @Override
    public Optional<EquipmentRef> findEquipment(long projectId, long equipId) {
        EquipmentEntity equipment = equipmentMapper.selectOne(Wrappers.lambdaQuery(EquipmentEntity.class)
                .eq(EquipmentEntity::getId, equipId)
                .eq(EquipmentEntity::getProjectId, projectId)
                .select(EquipmentEntity::getId, EquipmentEntity::getCode, EquipmentEntity::getEquipType,
                        EquipmentEntity::getDeleted));
        if (equipment == null || Boolean.TRUE.equals(equipment.getDeleted())) {
            return Optional.empty();
        }
        return Optional.of(new EquipmentRef(equipment.getId(), equipment.getCode(),
                equipment.getEquipType()));
    }

    @Override
    public List<EquipPointRef> findBySemanticKeys(long projectId, long equipId,
            Collection<String> semanticKeys) {
        if (semanticKeys == null || semanticKeys.isEmpty()) {
            return List.of();
        }
        return pointMapper.selectList(Wrappers.lambdaQuery(PointEntity.class)
                        .eq(PointEntity::getProjectId, projectId)
                        .eq(PointEntity::getEquipId, equipId)
                        .eq(PointEntity::getDeleted, false)
                        .in(PointEntity::getSemanticKey, semanticKeys)
                        .select(PointEntity::getId, PointEntity::getSemanticKey,
                                PointEntity::getValueType, PointEntity::getUnit))
                .stream()
                .map(entity -> new EquipPointRef(entity.getId(), entity.getSemanticKey(),
                        entity.getValueType() == null ? null : entity.getValueType().name(),
                        entity.getUnit()))
                .toList();
    }
}
