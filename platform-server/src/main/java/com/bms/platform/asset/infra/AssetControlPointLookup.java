package com.bms.platform.asset.infra;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.bms.platform.asset.api.ControlPointLookup;
import com.bms.platform.asset.api.ControlPointRef;
import com.bms.platform.asset.infra.entity.ChannelEntity;
import com.bms.platform.asset.infra.entity.EquipmentEntity;
import com.bms.platform.asset.infra.entity.FieldDeviceEntity;
import com.bms.platform.asset.infra.entity.GatewayEntity;
import com.bms.platform.asset.infra.entity.PointEntity;
import com.bms.platform.asset.infra.entity.ProjectEntity;
import com.bms.platform.asset.infra.mapper.ChannelMapper;
import com.bms.platform.asset.infra.mapper.EquipmentMapper;
import com.bms.platform.asset.infra.mapper.FieldDeviceMapper;
import com.bms.platform.asset.infra.mapper.GatewayMapper;
import com.bms.platform.asset.infra.mapper.PointMapper;
import com.bms.platform.asset.infra.mapper.ProjectMapper;
import com.bms.platform.shared.tenant.TenantIgnore;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * {@link ControlPointLookup} 的 M02 实现：点位 → 通信设备 → 通道 → 网关 → 项目。
 *
 * <p>控制校验可能在没有 {@code X-Project-Id} 的后台线程中调用（例如超时处理），
 * 因此显式遍历并过滤 {@code project_id}，不依赖多租户插件。
 */
@Service
public class AssetControlPointLookup implements ControlPointLookup {

    private final PointMapper pointMapper;

    private final FieldDeviceMapper fieldDeviceMapper;

    private final ChannelMapper channelMapper;

    private final GatewayMapper gatewayMapper;

    private final EquipmentMapper equipmentMapper;

    private final ProjectMapper projectMapper;

    public AssetControlPointLookup(PointMapper pointMapper, FieldDeviceMapper fieldDeviceMapper,
            ChannelMapper channelMapper, GatewayMapper gatewayMapper, EquipmentMapper equipmentMapper,
            ProjectMapper projectMapper) {
        this.pointMapper = pointMapper;
        this.fieldDeviceMapper = fieldDeviceMapper;
        this.channelMapper = channelMapper;
        this.gatewayMapper = gatewayMapper;
        this.equipmentMapper = equipmentMapper;
        this.projectMapper = projectMapper;
    }

    @Override
    public Optional<ControlPointRef> find(long projectId, long pointId) {
        return TenantIgnore.call(() -> load(projectId, pointId));
    }

    private Optional<ControlPointRef> load(long projectId, long pointId) {
        PointEntity point = pointMapper.selectOne(Wrappers.lambdaQuery(PointEntity.class)
                .eq(PointEntity::getId, pointId)
                .eq(PointEntity::getProjectId, projectId));
        if (point == null) {
            return Optional.empty();
        }
        ProjectEntity project = projectMapper.selectById(projectId);
        Long spaceId = resolveSpaceId(point);
        GatewayEntity gateway = resolveGateway(point);
        return Optional.of(new ControlPointRef(
                point.getId(),
                point.getProjectId(),
                project == null ? null : project.getCode(),
                point.getEquipId(),
                spaceId,
                Boolean.TRUE.equals(point.getWritable()),
                !Boolean.FALSE.equals(point.getEnabled()),
                point.getValueType() == null ? null : point.getValueType().name(),
                point.getUnit(),
                gateway == null ? null : gateway.getId(),
                gateway == null ? null : gateway.getCode(),
                gateway != null && !Boolean.FALSE.equals(gateway.getEnabled()),
                gateway == null || gateway.getConfigVersion() == null ? 0L : gateway.getConfigVersion(),
                gateway == null || gateway.getAppliedConfigVersion() == null
                        ? 0L : gateway.getAppliedConfigVersion(),
                point.getWritePolicy()));
    }

    /** 数据权限归属空间：优先点位自身空间，其次所属设备的空间。 */
    private Long resolveSpaceId(PointEntity point) {
        if (point.getSpaceId() != null || point.getEquipId() == null) {
            return point.getSpaceId();
        }
        EquipmentEntity equipment = equipmentMapper.selectById(point.getEquipId());
        return equipment == null ? null : equipment.getSpaceId();
    }

    private GatewayEntity resolveGateway(PointEntity point) {
        if (point.getFieldDeviceId() == null) {
            return null;
        }
        FieldDeviceEntity device = fieldDeviceMapper.selectById(point.getFieldDeviceId());
        if (device == null) {
            return null;
        }
        ChannelEntity channel = channelMapper.selectById(device.getChannelId());
        if (channel == null || channel.getGatewayId() == null) {
            return null;
        }
        return gatewayMapper.selectById(channel.getGatewayId());
    }
}
