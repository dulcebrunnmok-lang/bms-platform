package com.bms.platform.asset.infra;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.bms.platform.asset.api.GatewayHealthLookup;
import com.bms.platform.asset.infra.entity.ChannelEntity;
import com.bms.platform.asset.infra.entity.FieldDeviceEntity;
import com.bms.platform.asset.infra.entity.GatewayEntity;
import com.bms.platform.asset.infra.entity.PointEntity;
import com.bms.platform.asset.infra.mapper.ChannelMapper;
import com.bms.platform.asset.infra.mapper.FieldDeviceMapper;
import com.bms.platform.asset.infra.mapper.GatewayMapper;
import com.bms.platform.asset.infra.mapper.PointMapper;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * {@link GatewayHealthLookup} 的 M02 实现（运维总览与采集质量）。
 *
 * <p>点位归属网关的链路为 point → field_device → channel → gateway。
 */
@Service
public class AssetGatewayHealthLookup implements GatewayHealthLookup {

    private final GatewayMapper gatewayMapper;

    private final ChannelMapper channelMapper;

    private final FieldDeviceMapper fieldDeviceMapper;

    private final PointMapper pointMapper;

    public AssetGatewayHealthLookup(GatewayMapper gatewayMapper, ChannelMapper channelMapper,
            FieldDeviceMapper fieldDeviceMapper, PointMapper pointMapper) {
        this.gatewayMapper = gatewayMapper;
        this.channelMapper = channelMapper;
        this.fieldDeviceMapper = fieldDeviceMapper;
        this.pointMapper = pointMapper;
    }

    @Override
    public List<GatewayHealth> list(long projectId) {
        return gatewayMapper.selectList(new QueryWrapper<GatewayEntity>()
                        .eq("project_id", projectId).eq("deleted", false).orderByAsc("id"))
                .stream()
                .map(entity -> new GatewayHealth(entity.getId(), entity.getCode(), entity.getName(),
                        Boolean.TRUE.equals(entity.getEnabled()), entity.getConfigVersion(),
                        entity.getAppliedConfigVersion(), entity.getSwVersion(), entity.getLastSeenAt()))
                .toList();
    }

    @Override
    public Map<Long, Long> pointCountsByGateway(long projectId, Collection<Long> gatewayIds) {
        if (gatewayIds == null || gatewayIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, Long> channelToGateway = new HashMap<>();
        for (ChannelEntity channel : channelMapper.selectList(new QueryWrapper<ChannelEntity>()
                .eq("project_id", projectId).in("gateway_id", gatewayIds)
                .select("id", "gateway_id"))) {
            channelToGateway.put(channel.getId(), channel.getGatewayId());
        }
        if (channelToGateway.isEmpty()) {
            return Map.of();
        }
        Map<Long, Long> deviceToGateway = new HashMap<>();
        for (FieldDeviceEntity device : fieldDeviceMapper.selectList(new QueryWrapper<FieldDeviceEntity>()
                .eq("project_id", projectId).in("channel_id", channelToGateway.keySet())
                .select("id", "channel_id"))) {
            deviceToGateway.put(device.getId(), channelToGateway.get(device.getChannelId()));
        }
        if (deviceToGateway.isEmpty()) {
            return Map.of();
        }
        List<PointEntity> points = pointMapper.selectList(new QueryWrapper<PointEntity>()
                .eq("project_id", projectId).eq("deleted", false)
                .in("field_device_id", deviceToGateway.keySet())
                .select("field_device_id"));
        Map<Long, Long> counts = new HashMap<>();
        for (PointEntity point : points) {
            Long gatewayId = deviceToGateway.get(point.getFieldDeviceId());
            if (gatewayId != null) {
                counts.merge(gatewayId, 1L, Long::sum);
            }
        }
        return counts;
    }

    @Override
    public List<Long> pointIdsOfGateway(long projectId, long gatewayId) {
        Map<Long, Long> channelToGateway = new HashMap<>();
        for (ChannelEntity channel : channelMapper.selectList(new QueryWrapper<ChannelEntity>()
                .eq("project_id", projectId).eq("gateway_id", gatewayId)
                .select("id", "gateway_id"))) {
            channelToGateway.put(channel.getId(), channel.getGatewayId());
        }
        if (channelToGateway.isEmpty()) {
            return List.of();
        }
        List<Long> deviceIds = fieldDeviceMapper.selectList(new QueryWrapper<FieldDeviceEntity>()
                        .eq("project_id", projectId).in("channel_id", channelToGateway.keySet())
                        .select("id"))
                .stream().map(FieldDeviceEntity::getId).toList();
        if (deviceIds.isEmpty()) {
            return List.of();
        }
        return pointMapper.selectList(new QueryWrapper<PointEntity>()
                        .eq("project_id", projectId).eq("deleted", false)
                        .in("field_device_id", deviceIds).select("id"))
                .stream().map(PointEntity::getId).toList();
    }
}
