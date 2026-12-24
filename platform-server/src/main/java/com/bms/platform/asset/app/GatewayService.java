package com.bms.platform.asset.app;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.bms.platform.asset.api.AssetErrorCode;
import com.bms.platform.asset.app.view.ConfigStatusView;
import com.bms.platform.asset.app.view.GatewayView;
import com.bms.platform.asset.infra.entity.ChannelEntity;
import com.bms.platform.asset.infra.entity.GatewayEntity;
import com.bms.platform.asset.infra.mapper.ChannelMapper;
import com.bms.platform.asset.infra.mapper.GatewayMapper;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.id.SnowflakeIdGenerator;
import com.bms.platform.shared.web.PageParams;
import com.bms.platform.shared.web.PageResult;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 采集网关（domain-model 6.1）。
 *
 * <p>采集拓扑是项目级配置：按项目权限（{@link AssetAccessGuard#requireProject()}）控制，
 * 不按空间子树裁剪。
 */
@Service
public class GatewayService {

    private final GatewayMapper gatewayMapper;

    private final ChannelMapper channelMapper;

    private final SpaceService spaceService;

    private final AssetAccessGuard accessGuard;

    private final SnowflakeIdGenerator idGenerator;

    public GatewayService(GatewayMapper gatewayMapper, ChannelMapper channelMapper, SpaceService spaceService,
            AssetAccessGuard accessGuard, SnowflakeIdGenerator idGenerator) {
        this.gatewayMapper = gatewayMapper;
        this.channelMapper = channelMapper;
        this.spaceService = spaceService;
        this.accessGuard = accessGuard;
        this.idGenerator = idGenerator;
    }

    /** GET /gateways。 */
    public PageResult<GatewayView> list(long projectId, PageParams params) {
        LambdaQueryWrapper<GatewayEntity> wrapper = Wrappers.lambdaQuery(GatewayEntity.class)
                .eq(GatewayEntity::getProjectId, projectId)
                .orderByAsc(GatewayEntity::getCode);
        IPage<GatewayEntity> page = gatewayMapper.selectPage(new Page<>(params.page(), params.size()), wrapper);
        List<GatewayView> items = page.getRecords().stream().map(GatewayService::toView).toList();
        return new PageResult<>(items, page.getTotal(), params.page(), params.size());
    }

    /** GET /gateways/{id}。 */
    public GatewayView get(long projectId, long id) {
        return toView(requireGateway(projectId, id));
    }

    /** POST /gateways：初始配置版本为 1。 */
    @Transactional
    public GatewayView create(long projectId, GatewayCommand command) {
        assertCodeAvailable(projectId, command.code(), null);
        if (command.spaceId() != null) {
            spaceService.requireVisibleSpace(projectId, command.spaceId());
        }
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        Long actorId = accessGuard.currentUserId();
        GatewayEntity entity = new GatewayEntity();
        entity.setId(idGenerator.nextId());
        entity.setProjectId(projectId);
        entity.setCode(command.code());
        entity.setName(command.name());
        entity.setSpaceId(command.spaceId());
        entity.setCertFingerprint(command.certFingerprint());
        entity.setConfigVersion(1L);
        entity.setEnabled(command.enabled() == null || command.enabled());
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        entity.setCreatedBy(actorId);
        entity.setUpdatedBy(actorId);
        entity.setVersion(0);
        entity.setDeleted(false);
        gatewayMapper.insert(entity);
        return toView(entity);
    }

    /** PUT /gateways/{id}：网关自身的名称/证书/启用状态不是“下级配置变更”，不递增 config_version。 */
    @Transactional
    public GatewayView update(long projectId, long id, GatewayCommand command) {
        GatewayEntity entity = requireGateway(projectId, id);
        if (command.version() == null || !command.version().equals(entity.getVersion())) {
            throw new BizException(AssetErrorCode.VERSION_CONFLICT, "网关已被他人修改，请刷新后重试");
        }
        if (!entity.getCode().equals(command.code())) {
            assertCodeAvailable(projectId, command.code(), id);
        }
        if (command.spaceId() != null) {
            spaceService.requireVisibleSpace(projectId, command.spaceId());
        }
        entity.setCode(command.code());
        entity.setName(command.name());
        entity.setSpaceId(command.spaceId());
        entity.setCertFingerprint(command.certFingerprint());
        if (command.enabled() != null) {
            entity.setEnabled(command.enabled());
        }
        entity.setUpdatedAt(OffsetDateTime.now(ZoneOffset.UTC));
        entity.setUpdatedBy(accessGuard.currentUserId());
        entity.setVersion(entity.getVersion() + 1);
        gatewayMapper.updateById(entity);
        return toView(entity);
    }

    /** DELETE /gateways/{id}：仍有通道时禁止删除（422）。 */
    @Transactional
    public void delete(long projectId, long id) {
        requireGateway(projectId, id);
        Long channels = channelMapper.selectCount(Wrappers.lambdaQuery(ChannelEntity.class)
                .eq(ChannelEntity::getProjectId, projectId)
                .eq(ChannelEntity::getGatewayId, id));
        if (channels != null && channels > 0) {
            throw new BizException(AssetErrorCode.GATEWAY_HAS_CHANNELS, "网关下仍有通道，不能删除");
        }
        gatewayMapper.deleteById(id);
    }

    /** GET /gateways/{id}/config-status。 */
    public ConfigStatusView configStatus(long projectId, long id) {
        GatewayEntity gateway = requireGateway(projectId, id);
        boolean consistent = gateway.getAppliedConfigVersion() != null
                && Objects.equals(gateway.getConfigVersion(), gateway.getAppliedConfigVersion());
        return new ConfigStatusView(gateway.getId(), valueOrZero(gateway.getConfigVersion()),
                gateway.getAppliedConfigVersion(), consistent, null);
    }

    /** 取网关；不存在返回 404。 */
    public GatewayEntity requireGateway(long projectId, long id) {
        GatewayEntity gateway = gatewayMapper.selectOne(Wrappers.lambdaQuery(GatewayEntity.class)
                .eq(GatewayEntity::getId, id)
                .eq(GatewayEntity::getProjectId, projectId));
        if (gateway == null) {
            throw new BizException(AssetErrorCode.GATEWAY_NOT_FOUND, "网关不存在");
        }
        return gateway;
    }

    private void assertCodeAvailable(long projectId, String code, Long excludeId) {
        GatewayEntity existing = gatewayMapper.selectOne(Wrappers.lambdaQuery(GatewayEntity.class)
                .eq(GatewayEntity::getProjectId, projectId)
                .eq(GatewayEntity::getCode, code));
        if (existing != null && !existing.getId().equals(excludeId)) {
            throw new BizException(AssetErrorCode.GATEWAY_CODE_EXISTS, "网关编码已存在：" + code);
        }
    }

    private static long valueOrZero(Long value) {
        return value == null ? 0L : value;
    }

    private static GatewayView toView(GatewayEntity entity) {
        return new GatewayView(
                entity.getId(),
                entity.getCode(),
                entity.getName(),
                entity.getSpaceId(),
                entity.getCertFingerprint(),
                valueOrZero(entity.getConfigVersion()),
                entity.getAppliedConfigVersion(),
                entity.getSwVersion(),
                entity.getLastSeenAt(),
                Boolean.TRUE.equals(entity.getEnabled()),
                entity.getVersion() == null ? 0 : entity.getVersion());
    }
}
