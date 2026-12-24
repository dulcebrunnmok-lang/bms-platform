package com.bms.platform.asset.app;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.bms.platform.asset.api.AssetErrorCode;
import com.bms.platform.asset.app.view.ChannelView;
import com.bms.platform.asset.infra.entity.ChannelEntity;
import com.bms.platform.asset.infra.entity.FieldDeviceEntity;
import com.bms.platform.asset.infra.mapper.ChannelMapper;
import com.bms.platform.asset.infra.mapper.FieldDeviceMapper;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.id.SnowflakeIdGenerator;
import com.bms.platform.shared.json.JsonSchemaValidator;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 通道（domain-model 6.2）：参数按 {@code contracts/schemas/channel.params.schema.json} 校验。
 *
 * <p>通道的任何变更都会让所属网关 {@code config_version} 加 1（领域不变量 9）。
 */
@Service
public class ChannelService {

    private static final String PARAMS_SCHEMA = "channel.params";

    private final ChannelMapper channelMapper;

    private final FieldDeviceMapper fieldDeviceMapper;

    private final GatewayService gatewayService;

    private final TopologyConfigVersionService configVersionService;

    private final JsonSchemaValidator schemaValidator;

    private final ObjectMapper objectMapper;

    private final AssetAccessGuard accessGuard;

    private final SnowflakeIdGenerator idGenerator;

    public ChannelService(ChannelMapper channelMapper, FieldDeviceMapper fieldDeviceMapper,
            GatewayService gatewayService, TopologyConfigVersionService configVersionService,
            JsonSchemaValidator schemaValidator, ObjectMapper objectMapper, AssetAccessGuard accessGuard,
            SnowflakeIdGenerator idGenerator) {
        this.channelMapper = channelMapper;
        this.fieldDeviceMapper = fieldDeviceMapper;
        this.gatewayService = gatewayService;
        this.configVersionService = configVersionService;
        this.schemaValidator = schemaValidator;
        this.objectMapper = objectMapper;
        this.accessGuard = accessGuard;
        this.idGenerator = idGenerator;
    }

    /** GET /channels?gatewayId=。 */
    public List<ChannelView> list(long projectId, long gatewayId) {
        gatewayService.requireGateway(projectId, gatewayId);
        return listByGateway(projectId, gatewayId).stream().map(ChannelService::toView).toList();
    }

    /** POST /channels。 */
    @Transactional
    public ChannelView create(long projectId, ChannelCommand command) {
        requireCommandValue(command);
        gatewayService.requireGateway(projectId, command.gatewayId());
        validateParams(command);
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        Long actorId = accessGuard.currentUserId();
        ChannelEntity entity = new ChannelEntity();
        entity.setId(idGenerator.nextId());
        entity.setProjectId(projectId);
        entity.setGatewayId(command.gatewayId());
        entity.setName(command.name());
        entity.setProtocol(command.protocol());
        entity.setParams(command.params());
        entity.setEnabled(command.enabled() == null || command.enabled());
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        entity.setCreatedBy(actorId);
        entity.setUpdatedBy(actorId);
        entity.setVersion(0);
        entity.setDeleted(false);
        channelMapper.insert(entity);
        configVersionService.bump(projectId, entity.getGatewayId());
        return toView(entity);
    }

    /** PUT /channels/{id}：允许改挂到同项目的另一个网关，此时两个网关的配置版本都 +1。 */
    @Transactional
    public ChannelView update(long projectId, long id, ChannelCommand command) {
        ChannelEntity entity = requireChannel(projectId, id);
        requireCommandValue(command);
        if (!entity.getGatewayId().equals(command.gatewayId())) {
            gatewayService.requireGateway(projectId, command.gatewayId());
        }
        validateParams(command);
        Long previousGatewayId = entity.getGatewayId();
        entity.setGatewayId(command.gatewayId());
        entity.setName(command.name());
        entity.setProtocol(command.protocol());
        entity.setParams(command.params());
        if (command.enabled() != null) {
            entity.setEnabled(command.enabled());
        }
        entity.setUpdatedAt(OffsetDateTime.now(ZoneOffset.UTC));
        entity.setUpdatedBy(accessGuard.currentUserId());
        entity.setVersion(entity.getVersion() + 1);
        channelMapper.updateById(entity);
        configVersionService.bump(projectId, previousGatewayId);
        if (!previousGatewayId.equals(entity.getGatewayId())) {
            configVersionService.bump(projectId, entity.getGatewayId());
        }
        return toView(entity);
    }

    /** DELETE /channels/{id}：仍有通信设备时禁止删除（422）。 */
    @Transactional
    public void delete(long projectId, long id) {
        ChannelEntity entity = requireChannel(projectId, id);
        Long devices = fieldDeviceMapper.selectCount(Wrappers.lambdaQuery(FieldDeviceEntity.class)
                .eq(FieldDeviceEntity::getProjectId, projectId)
                .eq(FieldDeviceEntity::getChannelId, id));
        if (devices != null && devices > 0) {
            throw new BizException(AssetErrorCode.CHANNEL_HAS_DEVICES, "通道下仍有通信设备，不能删除");
        }
        channelMapper.deleteById(id);
        configVersionService.bump(projectId, entity.getGatewayId());
    }

    /** 取通道；不存在返回 404。 */
    public ChannelEntity requireChannel(long projectId, long id) {
        ChannelEntity channel = channelMapper.selectOne(Wrappers.lambdaQuery(ChannelEntity.class)
                .eq(ChannelEntity::getId, id)
                .eq(ChannelEntity::getProjectId, projectId));
        if (channel == null) {
            throw new BizException(AssetErrorCode.CHANNEL_NOT_FOUND, "通道不存在");
        }
        return channel;
    }

    /** 网关下的全部通道（含停用，网关配置接口按需过滤）。 */
    public List<ChannelEntity> listByGateway(long projectId, long gatewayId) {
        LambdaQueryWrapper<ChannelEntity> wrapper = Wrappers.lambdaQuery(ChannelEntity.class)
                .eq(ChannelEntity::getProjectId, projectId)
                .eq(ChannelEntity::getGatewayId, gatewayId)
                .orderByAsc(ChannelEntity::getName);
        return channelMapper.selectList(wrapper);
    }

    private void requireCommandValue(ChannelCommand command) {
        if (command.gatewayId() == null) {
            throw BizException.invalidArgument("gatewayId 不能为空");
        }
        if (command.protocol() == null) {
            throw BizException.invalidArgument("protocol 不能为空");
        }
        if (command.params() == null || command.params().isEmpty()) {
            throw BizException.invalidArgument("params 不能为空");
        }
    }

    private void validateParams(ChannelCommand command) {
        schemaValidator.validate(PARAMS_SCHEMA, objectMapper.valueToTree(command.params()));
    }

    private static ChannelView toView(ChannelEntity entity) {
        return new ChannelView(
                entity.getId(),
                entity.getGatewayId(),
                entity.getName(),
                entity.getProtocol() == null ? null : entity.getProtocol().name(),
                entity.getParams(),
                Boolean.TRUE.equals(entity.getEnabled()));
    }
}
