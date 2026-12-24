package com.bms.platform.asset.infra;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.bms.platform.asset.api.AlarmPointLookup;
import com.bms.platform.asset.api.AlarmPointRef;
import com.bms.platform.asset.infra.entity.ChannelEntity;
import com.bms.platform.asset.infra.entity.EquipmentEntity;
import com.bms.platform.asset.infra.entity.FieldDeviceEntity;
import com.bms.platform.asset.infra.entity.GatewayEntity;
import com.bms.platform.asset.infra.entity.PointEntity;
import com.bms.platform.asset.infra.entity.SpaceEntity;
import com.bms.platform.asset.infra.mapper.ChannelMapper;
import com.bms.platform.asset.infra.mapper.EquipmentMapper;
import com.bms.platform.asset.infra.mapper.FieldDeviceMapper;
import com.bms.platform.asset.infra.mapper.PointMapper;
import com.bms.platform.asset.infra.mapper.SpaceMapper;
import com.bms.platform.shared.tenant.TenantIgnore;
import java.util.ArrayList;
import java.util.List;import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * {@link AlarmPointLookup} 的 M02 实现（domain-model 9.1 语义选择器）。
 *
 * <p>选择器条件为“全部满足”：设备类型、标记、值标签、语义键、空间子树。
 * 告警引擎在后台线程调用，不依赖请求上下文的多租户插件。
 */
@Service
public class AssetAlarmPointLookup implements AlarmPointLookup {

    private final PointMapper pointMapper;

    private final EquipmentMapper equipmentMapper;

    private final SpaceMapper spaceMapper;

    private final FieldDeviceMapper fieldDeviceMapper;

    private final ChannelMapper channelMapper;

    public AssetAlarmPointLookup(PointMapper pointMapper, EquipmentMapper equipmentMapper,
            SpaceMapper spaceMapper, FieldDeviceMapper fieldDeviceMapper, ChannelMapper channelMapper) {
        this.pointMapper = pointMapper;
        this.equipmentMapper = equipmentMapper;
        this.spaceMapper = spaceMapper;
        this.fieldDeviceMapper = fieldDeviceMapper;
        this.channelMapper = channelMapper;
    }

    @Override
    public Optional<AlarmPointRef> find(long projectId, long pointId) {
        return TenantIgnore.call(() -> {
            PointEntity point = pointMapper.selectOne(Wrappers.lambdaQuery(PointEntity.class)
                    .eq(PointEntity::getId, pointId)
                    .eq(PointEntity::getProjectId, projectId));
            if (point == null || Boolean.TRUE.equals(point.getDeleted())) {
                return Optional.empty();
            }
            EquipmentEntity equipment = point.getEquipId() == null
                    ? null : equipmentMapper.selectById(point.getEquipId());
            return Optional.of(toRef(point, equipment, gatewayIdOf(point)));
        });
    }

    @Override
    public List<AlarmPointRef> match(long projectId, Map<String, Object> selector) {
        if (selector == null || selector.isEmpty()) {
            return List.of();
        }
        return TenantIgnore.call(() -> {
            List<PointEntity> points = pointMapper.selectList(Wrappers.lambdaQuery(PointEntity.class)
                    .eq(PointEntity::getProjectId, projectId)
                    .eq(PointEntity::getEnabled, true)
                    .eq(PointEntity::getDeleted, false));
            if (points.isEmpty()) {
                return List.of();
            }
            List<EquipmentEntity> equipments = equipmentMapper.selectList(
                    Wrappers.lambdaQuery(EquipmentEntity.class)
                            .eq(EquipmentEntity::getProjectId, projectId)
                            .eq(EquipmentEntity::getDeleted, false));
            Map<Long, EquipmentEntity> equipmentById = equipments.stream()
                    .collect(Collectors.toMap(EquipmentEntity::getId, e -> e, (a, b) -> a));

            Set<String> equipTypes = stringSet(selector.get("equipTypes"));
            Set<String> markers = stringSet(selector.get("markers"));
            Map<String, Object> tagValues = mapValue(selector.get("tagValues"));
            Set<String> semanticKeys = stringSet(selector.get("semanticKeys"));
            Set<Long> spaceIds = resolveSpaces(projectId, selector);

            List<AlarmPointRef> matched = new ArrayList<>();
            for (PointEntity point : points) {
                EquipmentEntity equipment = point.getEquipId() == null
                        ? null : equipmentById.get(point.getEquipId());
                if (!matches(point, equipment, equipTypes, markers, tagValues, semanticKeys, spaceIds)) {
                    continue;
                }
                matched.add(toRef(point, equipment, gatewayIdOf(point)));
            }
            return matched;
        });
    }

    private boolean matches(PointEntity point, EquipmentEntity equipment, Set<String> equipTypes,
            Set<String> markers, Map<String, Object> tagValues, Set<String> semanticKeys, Set<Long> spaceIds) {
        if (!equipTypes.isEmpty()) {
            if (equipment == null || equipment.getEquipType() == null
                    || !equipTypes.contains(equipment.getEquipType())) {
                return false;
            }
        }
        if (!markers.isEmpty()) {
            Set<String> pointMarkers = point.getMarkers() == null
                    ? Set.of() : Set.of(point.getMarkers());
            if (!pointMarkers.containsAll(markers)) {
                return false;
            }
        }
        if (!tagValues.isEmpty()) {
            Map<String, Object> actual = point.getTagValues();
            if (actual == null) {
                return false;
            }
            for (Map.Entry<String, Object> entry : tagValues.entrySet()) {
                if (!Objects.equals(actual.get(entry.getKey()), entry.getValue())) {
                    return false;
                }
            }
        }
        if (!semanticKeys.isEmpty()) {
            if (point.getSemanticKey() == null || !semanticKeys.contains(point.getSemanticKey())) {
                return false;
            }
        }
        if (!spaceIds.isEmpty()) {
            Long spaceId = effectiveSpaceId(point, equipment);
            if (spaceId == null || !spaceIds.contains(spaceId)) {
                return false;
            }
        }
        return true;
    }

    /** 选择器空间条件：默认包含子树。 */
    private Set<Long> resolveSpaces(long projectId, Map<String, Object> selector) {
        Object raw = selector.get("spaceId");
        if (raw == null) {
            return Set.of();
        }
        long spaceId;
        try {
            spaceId = Long.parseLong(String.valueOf(raw));
        } catch (NumberFormatException ex) {
            return Set.of(-1L);
        }
        SpaceEntity root = spaceMapper.selectOne(Wrappers.lambdaQuery(SpaceEntity.class)
                .eq(SpaceEntity::getId, spaceId)
                .eq(SpaceEntity::getProjectId, projectId));
        if (root == null) {
            return Set.of(-1L);
        }
        boolean subtree = !(selector.get("includeSubtree") instanceof Boolean include && !include);
        if (!subtree) {
            return Set.of(root.getId());
        }
        return spaceMapper.selectList(Wrappers.lambdaQuery(SpaceEntity.class)
                        .eq(SpaceEntity::getProjectId, projectId)
                        .likeRight(SpaceEntity::getPath, root.getPath()))
                .stream().map(SpaceEntity::getId).collect(Collectors.toSet());
    }

    private Long effectiveSpaceId(PointEntity point, EquipmentEntity equipment) {
        if (point.getSpaceId() != null) {
            return point.getSpaceId();
        }
        return equipment == null ? null : equipment.getSpaceId();
    }

    private Long gatewayIdOf(PointEntity point) {
        if (point.getFieldDeviceId() == null) {
            return null;
        }
        FieldDeviceEntity device = fieldDeviceMapper.selectById(point.getFieldDeviceId());
        if (device == null) {
            return null;
        }
        ChannelEntity channel = channelMapper.selectById(device.getChannelId());
        return channel == null ? null : channel.getGatewayId();
    }

    private AlarmPointRef toRef(PointEntity point, EquipmentEntity equipment, Long gatewayId) {
        return new AlarmPointRef(
                point.getId(),
                point.getProjectId(),
                point.getEquipId(),
                effectiveSpaceId(point, equipment),
                gatewayId,
                point.getCode(),
                point.getName(),
                point.getSemanticKey(),
                point.getValueType() == null ? null : point.getValueType().name(),
                point.getMarkers() == null ? List.of() : List.of(point.getMarkers()));
    }

    private static Set<String> stringSet(Object raw) {
        if (!(raw instanceof List<?> list)) {
            return Set.of();
        }
        return list.stream().filter(Objects::nonNull).map(String::valueOf).collect(Collectors.toSet());
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> mapValue(Object raw) {
        return raw instanceof Map<?, ?> map ? (Map<String, Object>) map : Map.of();
    }
}
