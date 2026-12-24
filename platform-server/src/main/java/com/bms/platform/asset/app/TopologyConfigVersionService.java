package com.bms.platform.asset.app;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.bms.platform.asset.api.GatewayConfigChanged;
import com.bms.platform.asset.infra.entity.GatewayConfigNotificationEntity;
import com.bms.platform.asset.infra.entity.GatewayEntity;
import com.bms.platform.asset.infra.entity.ProjectEntity;
import com.bms.platform.asset.infra.mapper.GatewayConfigNotificationMapper;
import com.bms.platform.asset.infra.mapper.GatewayMapper;
import com.bms.platform.asset.infra.mapper.ProjectMapper;
import com.bms.platform.shared.id.SnowflakeIdGenerator;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 网关配置版本维护（领域不变量 9）。
 *
 * <p>网关下通道、通信设备或点位的任何变更，都必须在<b>同一个事务</b>中让 {@code config_version} 加 1，
 * 并写入发件箱 {@code gateway_config_notification}（Transactional Outbox）。因此本服务使用
 * {@link Propagation#MANDATORY}：调用方必须已经开启事务，避免版本与业务数据不一致。
 *
 * <p>发件箱记录由 MQTT 配置下发执行器投递（T21）；本任务只保证记录与进程内事件可靠落库。
 */
@Service
public class TopologyConfigVersionService {

    private static final Logger log = LoggerFactory.getLogger(TopologyConfigVersionService.class);

    private final GatewayMapper gatewayMapper;

    private final GatewayConfigNotificationMapper notificationMapper;

    private final ProjectMapper projectMapper;

    private final SnowflakeIdGenerator idGenerator;

    private final ApplicationEventPublisher eventPublisher;

    public TopologyConfigVersionService(GatewayMapper gatewayMapper,
            GatewayConfigNotificationMapper notificationMapper, ProjectMapper projectMapper,
            SnowflakeIdGenerator idGenerator, ApplicationEventPublisher eventPublisher) {
        this.gatewayMapper = gatewayMapper;
        this.notificationMapper = notificationMapper;
        this.projectMapper = projectMapper;
        this.idGenerator = idGenerator;
        this.eventPublisher = eventPublisher;
    }

    /** 配置版本 +1 并写入配置变更通知；网关不存在时静默跳过（调用方已校验）。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public void bump(long projectId, long gatewayId) {
        if (gatewayId <= 0) {
            return;
        }
        int updated = gatewayMapper.update(null, Wrappers.lambdaUpdate(GatewayEntity.class)
                .eq(GatewayEntity::getId, gatewayId)
                .eq(GatewayEntity::getProjectId, projectId)
                .setSql("config_version = config_version + 1")
                .set(GatewayEntity::getUpdatedAt, OffsetDateTime.now(ZoneOffset.UTC)));
        if (updated == 0) {
            log.warn("配置版本递增失败，网关不存在 projectId={} gatewayId={}", projectId, gatewayId);
            return;
        }
        GatewayEntity gateway = gatewayMapper.selectById(gatewayId);
        if (gateway == null) {
            return;
        }
        String topic = projectCode(projectId) + "/" + gateway.getCode() + "/config";
        GatewayConfigNotificationEntity notification = new GatewayConfigNotificationEntity();
        notification.setId(idGenerator.nextId());
        notification.setProjectId(projectId);
        notification.setGatewayId(gatewayId);
        notification.setConfigVersion(gateway.getConfigVersion());
        notification.setTopic(topic);
        notification.setPayload(Map.of("type", "config", "body", Map.of("version", gateway.getConfigVersion())));
        notification.setStatus("PENDING");
        notification.setCreatedAt(OffsetDateTime.now(ZoneOffset.UTC));
        notificationMapper.insert(notification);
        eventPublisher.publishEvent(new GatewayConfigChanged(projectId, gatewayId, gateway.getCode(),
                gateway.getConfigVersion(), topic));
    }

    private String projectCode(long projectId) {
        ProjectEntity project = projectMapper.selectById(projectId);
        return project == null ? Long.toString(projectId) : project.getCode();
    }
}
