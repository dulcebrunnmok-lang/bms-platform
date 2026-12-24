package com.bms.platform.asset.app;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.bms.platform.asset.api.AssetErrorCode;
import com.bms.platform.asset.app.view.FieldDeviceView;
import com.bms.platform.asset.domain.ChannelProtocol;
import com.bms.platform.asset.infra.entity.ChannelEntity;
import com.bms.platform.asset.infra.entity.FieldDeviceEntity;
import com.bms.platform.asset.infra.entity.PointEntity;
import com.bms.platform.asset.infra.mapper.FieldDeviceMapper;
import com.bms.platform.asset.infra.mapper.PointMapper;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.id.SnowflakeIdGenerator;
import com.bms.platform.shared.json.JsonSchemaValidator;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 通信设备（domain-model 6.3）：地址按通道协议与 {@code field_device.address.schema.json} 校验。
 *
 * <p>通信设备的任何变更都会让所属网关 {@code config_version} 加 1（领域不变量 9）。
 */
@Service
public class FieldDeviceService {

    private static final String ADDRESS_SCHEMA = "field_device.address";

    private final FieldDeviceMapper fieldDeviceMapper;

    private final PointMapper pointMapper;

    private final ChannelService channelService;

    private final TopologyConfigVersionService configVersionService;

    private final JsonSchemaValidator schemaValidator;

    private final ObjectMapper objectMapper;

    private final AssetAccessGuard accessGuard;

    private final SnowflakeIdGenerator idGenerator;

    public FieldDeviceService(FieldDeviceMapper fieldDeviceMapper, PointMapper pointMapper,
            ChannelService channelService, TopologyConfigVersionService configVersionService,
            JsonSchemaValidator schemaValidator, ObjectMapper objectMapper, AssetAccessGuard accessGuard,
            SnowflakeIdGenerator idGenerator) {
        this.fieldDeviceMapper = fieldDeviceMapper;
        this.pointMapper = pointMapper;
        this.channelService = channelService;
        this.configVersionService = configVersionService;
        this.schemaValidator = schemaValidator;
        this.objectMapper = objectMapper;
        this.accessGuard = accessGuard;
        this.idGenerator = idGenerator;
    }

    /** GET /field-devices?channelId=。 */
    public List<FieldDeviceView> list(long projectId, Long channelId) {
        LambdaQueryWrapper<FieldDeviceEntity> wrapper = Wrappers.lambdaQuery(FieldDeviceEntity.class)
                .eq(FieldDeviceEntity::getProjectId, projectId);
        if (channelId != null) {
            channelService.requireChannel(projectId, channelId);
            wrapper.eq(FieldDeviceEntity::getChannelId, channelId);
        }
        wrapper.orderByAsc(FieldDeviceEntity::getName);
        return fieldDeviceMapper.selectList(wrapper).stream().map(FieldDeviceService::toView).toList();
    }

    /** POST /field-devices。 */
    @Transactional
    public FieldDeviceView create(long projectId, FieldDeviceCommand command) {
        if (command.channelId() == null) {
            throw BizException.invalidArgument("channelId 不能为空");
        }
        ChannelEntity channel = channelService.requireChannel(projectId, command.channelId());
        validateAddress(channel, command.address());
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        Long actorId = accessGuard.currentUserId();
        FieldDeviceEntity entity = new FieldDeviceEntity();
        entity.setId(idGenerator.nextId());
        entity.setProjectId(projectId);
        entity.setChannelId(command.channelId());
        entity.setName(command.name());
        entity.setAddress(command.address());
        entity.setVendor(command.vendor());
        entity.setModel(command.model());
        entity.setDefaultPollS(command.defaultPollS());
        entity.setEnabled(command.enabled() == null || command.enabled());
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        entity.setCreatedBy(actorId);
        entity.setUpdatedBy(actorId);
        entity.setVersion(0);
        entity.setDeleted(false);
        fieldDeviceMapper.insert(entity);
        configVersionService.bump(projectId, channel.getGatewayId());
        return toView(entity);
    }

    /** PUT /field-devices/{id}：允许改挂到同项目的另一个通道，此时两个网关的配置版本都 +1。 */
    @Transactional
    public FieldDeviceView update(long projectId, long id, FieldDeviceCommand command) {
        FieldDeviceEntity entity = requireFieldDevice(projectId, id);
        if (command.channelId() == null) {
            throw BizException.invalidArgument("channelId 不能为空");
        }
        ChannelEntity previousChannel = channelService.requireChannel(projectId, entity.getChannelId());
        ChannelEntity channel = previousChannel.getId().equals(command.channelId())
                ? previousChannel : channelService.requireChannel(projectId, command.channelId());
        validateAddress(channel, command.address());
        entity.setChannelId(command.channelId());
        entity.setName(command.name());
        entity.setAddress(command.address());
        entity.setVendor(command.vendor());
        entity.setModel(command.model());
        entity.setDefaultPollS(command.defaultPollS());
        if (command.enabled() != null) {
            entity.setEnabled(command.enabled());
        }
        entity.setUpdatedAt(OffsetDateTime.now(ZoneOffset.UTC));
        entity.setUpdatedBy(accessGuard.currentUserId());
        entity.setVersion(entity.getVersion() + 1);
        fieldDeviceMapper.updateById(entity);
        configVersionService.bump(projectId, previousChannel.getGatewayId());
        if (!previousChannel.getGatewayId().equals(channel.getGatewayId())) {
            configVersionService.bump(projectId, channel.getGatewayId());
        }
        return toView(entity);
    }

    /** DELETE /field-devices/{id}：仍有点位时禁止删除（422）。 */
    @Transactional
    public void delete(long projectId, long id) {
        FieldDeviceEntity entity = requireFieldDevice(projectId, id);
        Long points = pointMapper.selectCount(Wrappers.lambdaQuery(PointEntity.class)
                .eq(PointEntity::getProjectId, projectId)
                .eq(PointEntity::getFieldDeviceId, id));
        if (points != null && points > 0) {
            throw new BizException(AssetErrorCode.FIELD_DEVICE_HAS_POINTS, "通信设备下仍有点位，不能删除");
        }
        ChannelEntity channel = channelService.requireChannel(projectId, entity.getChannelId());
        fieldDeviceMapper.deleteById(id);
        configVersionService.bump(projectId, channel.getGatewayId());
    }

    /** 网关下全部通信设备的 ID（点位按网关过滤时使用）。 */
    public List<Long> idsByGateway(long projectId, long gatewayId) {
        List<Long> channelIds = channelService.listByGateway(projectId, gatewayId).stream()
                .map(ChannelEntity::getId)
                .toList();
        if (channelIds.isEmpty()) {
            return List.of();
        }
        return fieldDeviceMapper.selectList(Wrappers.lambdaQuery(FieldDeviceEntity.class)
                        .eq(FieldDeviceEntity::getProjectId, projectId)
                        .in(FieldDeviceEntity::getChannelId, channelIds)
                        .select(FieldDeviceEntity::getId))
                .stream()
                .map(FieldDeviceEntity::getId)
                .toList();
    }

    /** 取通信设备；不存在返回 404。 */
    public FieldDeviceEntity requireFieldDevice(long projectId, long id) {
        FieldDeviceEntity device = fieldDeviceMapper.selectOne(Wrappers.lambdaQuery(FieldDeviceEntity.class)
                .eq(FieldDeviceEntity::getId, id)
                .eq(FieldDeviceEntity::getProjectId, projectId));
        if (device == null) {
            throw new BizException(AssetErrorCode.FIELD_DEVICE_NOT_FOUND, "通信设备不存在");
        }
        return device;
    }

    /** 通信设备所属通道。 */
    public ChannelEntity channelOf(long projectId, long fieldDeviceId) {
        FieldDeviceEntity device = requireFieldDevice(projectId, fieldDeviceId);
        return channelService.requireChannel(projectId, device.getChannelId());
    }

    /** 通信设备所属网关 ID。 */
    public long gatewayIdOf(long projectId, long fieldDeviceId) {
        return channelOf(projectId, fieldDeviceId).getGatewayId();
    }

    private void validateAddress(ChannelEntity channel, Map<String, Object> address) {
        if (address == null || address.isEmpty()) {
            throw BizException.invalidArgument("address 不能为空");
        }
        ChannelProtocol protocol = channel.getProtocol();
        if (protocol == null) {
            return;
        }
        if (protocol.supportsAddressSchema()) {
            schemaValidator.validate(ADDRESS_SCHEMA, objectMapper.valueToTree(address));
        }
        String discriminator = protocol.deviceAddressField();
        if (discriminator != null && !address.containsKey(discriminator)) {
            throw new BizException(AssetErrorCode.PROTOCOL_ADDRESS_MISMATCH,
                    "通信设备地址与通道协议 " + protocol + " 不匹配，缺少 " + discriminator);
        }
    }

    private static FieldDeviceView toView(FieldDeviceEntity entity) {
        return new FieldDeviceView(
                entity.getId(),
                entity.getChannelId(),
                entity.getName(),
                entity.getAddress(),
                entity.getVendor(),
                entity.getModel(),
                entity.getDefaultPollS(),
                Boolean.TRUE.equals(entity.getEnabled()));
    }
}
