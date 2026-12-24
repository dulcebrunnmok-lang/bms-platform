package com.bms.platform.asset.app;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.bms.platform.asset.api.AssetErrorCode;
import com.bms.platform.asset.app.view.GatewayConfigView;
import com.bms.platform.asset.infra.entity.ChannelEntity;
import com.bms.platform.asset.infra.entity.FieldDeviceEntity;
import com.bms.platform.asset.infra.entity.GatewayEntity;
import com.bms.platform.asset.infra.entity.PointEntity;
import com.bms.platform.asset.infra.mapper.ChannelMapper;
import com.bms.platform.asset.infra.mapper.FieldDeviceMapper;
import com.bms.platform.asset.infra.mapper.GatewayMapper;
import com.bms.platform.asset.infra.mapper.PointMapper;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.tenant.TenantIgnore;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * 网关配置接口（contracts/openapi/gateway.yaml）：网关身份由客户端证书确定，
 * 只能拉取自己的配置（领域不变量 9 的测试场景）。
 *
 * <p>网关请求没有 {@code X-Project-Id}，因此查询在 {@link TenantIgnore} 中执行，
 * 并由网关记录的 {@code project_id} 显式过滤（dev-conventions 3.2 允许的系统级场景）。
 */
@Service
public class GatewayConfigService {

    private final GatewayMapper gatewayMapper;

    private final ChannelMapper channelMapper;

    private final FieldDeviceMapper fieldDeviceMapper;

    private final PointMapper pointMapper;

    public GatewayConfigService(GatewayMapper gatewayMapper, ChannelMapper channelMapper,
            FieldDeviceMapper fieldDeviceMapper, PointMapper pointMapper) {
        this.gatewayMapper = gatewayMapper;
        this.channelMapper = channelMapper;
        this.fieldDeviceMapper = fieldDeviceMapper;
        this.pointMapper = pointMapper;
    }

    /**
     * 按客户端证书指纹加载完整配置。
     *
     * @param fingerprint 客户端证书 SHA-256 指纹
     * @param version     网关已知的版本；与当前版本不一致时以服务端版本返回
     */
    public GatewayConfigView loadForGateway(String fingerprint, long version) {
        GatewayEntity gateway = TenantIgnore.call(() -> gatewayMapper.selectOne(
                Wrappers.lambdaQuery(GatewayEntity.class)
                        .eq(GatewayEntity::getCertFingerprint, fingerprint)));
        if (gateway == null) {
            throw new BizException(AssetErrorCode.CERTIFICATE_UNAUTHORIZED, "网关客户端证书未注册");
        }
        if (!Boolean.TRUE.equals(gateway.getEnabled())) {
            throw new BizException(AssetErrorCode.GATEWAY_NOT_FOUND, "网关不存在或已停用");
        }
        return TenantIgnore.call(() -> assemble(gateway));
    }

    private GatewayConfigView assemble(GatewayEntity gateway) {
        long projectId = gateway.getProjectId();
        List<ChannelEntity> channels = channelMapper.selectList(Wrappers.lambdaQuery(ChannelEntity.class)
                .eq(ChannelEntity::getProjectId, projectId)
                .eq(ChannelEntity::getGatewayId, gateway.getId())
                .eq(ChannelEntity::getEnabled, true)
                .orderByAsc(ChannelEntity::getName));
        List<Long> channelIds = channels.stream().map(ChannelEntity::getId).toList();
        List<FieldDeviceEntity> devices = channelIds.isEmpty() ? List.of()
                : fieldDeviceMapper.selectList(Wrappers.lambdaQuery(FieldDeviceEntity.class)
                        .eq(FieldDeviceEntity::getProjectId, projectId)
                        .in(FieldDeviceEntity::getChannelId, channelIds)
                        .eq(FieldDeviceEntity::getEnabled, true)
                        .orderByAsc(FieldDeviceEntity::getName));
        List<Long> pointIds = pointMapper.selectEnabledIdsByGateway(projectId, gateway.getId());
        List<PointEntity> points = pointIds.isEmpty() ? List.of()
                : pointMapper.selectBatchIds(pointIds).stream()
                        .sorted(java.util.Comparator.comparing(PointEntity::getCode))
                        .toList();

        return new GatewayConfigView(
                new GatewayConfigView.GatewayInfo(gateway.getId(), gateway.getCode(), gateway.getName(),
                        gateway.getConfigVersion() == null ? 0L : gateway.getConfigVersion()),
                channels.stream().map(channel -> new GatewayConfigView.ChannelConfig(channel.getId(),
                        channel.getName(), channel.getProtocol() == null ? null : channel.getProtocol().name(),
                        channel.getParams())).toList(),
                devices.stream().map(device -> new GatewayConfigView.FieldDeviceConfig(device.getId(),
                        device.getChannelId(), device.getName(), device.getAddress(),
                        device.getDefaultPollS())).toList(),
                points.stream().map(GatewayConfigService::toPointConfig).toList());
    }

    private static GatewayConfigView.PointConfig toPointConfig(PointEntity point) {
        boolean writable = Boolean.TRUE.equals(point.getWritable());
        return new GatewayConfigView.PointConfig(
                point.getId(),
                point.getFieldDeviceId(),
                point.getName(),
                point.getValueType() == null ? null : point.getValueType().name(),
                point.getAddress(),
                point.getTransform(),
                point.getUnit(),
                point.getPrecision(),
                point.getValidMin(),
                point.getValidMax(),
                point.getEnumMap(),
                point.getAcquireMode() == null ? null : point.getAcquireMode().name(),
                point.getPollS(),
                point.getStoreDeadband(),
                point.getHeartbeatS(),
                writable,
                writable ? writePriority(point.getWritePolicy()) : null,
                Boolean.TRUE.equals(point.getEnabled()));
    }

    /** 写优先级来自 write_policy.bacnetPriority，缺省 8（contracts/schemas/point.write_policy.schema.json）。 */
    private static int writePriority(Map<String, Object> writePolicy) {
        if (writePolicy != null && writePolicy.get("bacnetPriority") instanceof Number priority) {
            return priority.intValue();
        }
        return 8;
    }
}
