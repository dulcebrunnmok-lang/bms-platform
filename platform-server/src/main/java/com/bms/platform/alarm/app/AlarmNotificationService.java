package com.bms.platform.alarm.app;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.bms.platform.alarm.app.view.AlarmEventView;
import com.bms.platform.alarm.domain.AlarmStatus;
import com.bms.platform.alarm.infra.entity.AlarmEventEntity;
import com.bms.platform.alarm.infra.entity.AlarmNotifyPolicyEntity;
import com.bms.platform.alarm.infra.mapper.AlarmEventMapper;
import com.bms.platform.alarm.infra.mapper.AlarmNotifyPolicyMapper;
import com.bms.platform.shared.tenant.TenantContext;
import com.bms.platform.shared.tenant.TenantIgnore;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * 告警通知编排（M07）：按策略分发到站内/短信/企业微信/钉钉，并处理超时未确认的升级通知。
 *
 * <p>被父告警抑制的事件不通知；一条事件只升级一次。
 */
@Service
public class AlarmNotificationService {

    private static final Logger log = LoggerFactory.getLogger(AlarmNotificationService.class);

    private final AlarmNotifyPolicyMapper policyMapper;

    private final AlarmEventMapper eventMapper;

    private final Map<String, NotificationChannel> channels;

    private final com.bms.platform.alarm.infra.AlarmProperties properties;

    public AlarmNotificationService(AlarmNotifyPolicyMapper policyMapper, AlarmEventMapper eventMapper,
            List<NotificationChannel> channels, com.bms.platform.alarm.infra.AlarmProperties properties) {
        this.policyMapper = policyMapper;
        this.eventMapper = eventMapper;
        this.channels = new LinkedHashMap<>();
        for (NotificationChannel channel : channels) {
            this.channels.put(channel.kind(), channel);
        }
        this.properties = properties;
    }

    /** 新告警产生后立即通知（站内推送在秒级到达页面）。 */
    public void onRaised(AlarmEventEntity event) {
        if (event.getSuppressedBy() != null) {
            return;
        }
        AlarmNotifyPolicyEntity policy = policy(event.getNotifyPolicyId());
        dispatch(toView(event), policy, false);
        event.setLastNotifiedAt(OffsetDateTime.now());
        eventMapper.updateById(event);
    }

    /** 升级扫描：超过策略配置的分钟数仍未确认，通知上级一次。 */
    @Scheduled(fixedDelayString = "${bms.alarm.escalation-scan-ms:60000}")
    public void escalate() {
        if (!properties.isEnabled()) {
            return;
        }
        List<AlarmEventEntity> pending = TenantIgnore.call(() -> eventMapper.selectList(
                Wrappers.lambdaQuery(AlarmEventEntity.class)
                        .eq(AlarmEventEntity::getStatus, AlarmStatus.ACTIVE_UNACK)
                        .isNotNull(AlarmEventEntity::getNotifyPolicyId)
                        .isNull(AlarmEventEntity::getEscalatedAt)
                        .isNull(AlarmEventEntity::getSuppressedBy)));
        OffsetDateTime now = OffsetDateTime.now();
        for (AlarmEventEntity event : pending) {
            // 定时任务没有请求上下文：按告警所属项目建立上下文后再写入通知状态。
            try (TenantContext.Scope ignored = TenantContext.useProject(event.getProjectId())) {
                escalateOne(event, now);
            } catch (RuntimeException ex) {
                log.warn("告警升级失败 alarmId={}", event.getId(), ex);
            }
        }
    }

    private void escalateOne(AlarmEventEntity event, OffsetDateTime now) {
        AlarmNotifyPolicyEntity policy = policy(event.getNotifyPolicyId());
        if (policy == null || !Boolean.TRUE.equals(policy.getEnabled())
                || policy.getEscalateAfterMinutes() == null || policy.getEscalateAfterMinutes() <= 0) {
            return;
        }
        if (event.getTriggeredAt() == null || event.getTriggeredAt()
                .plus(Duration.ofMinutes(policy.getEscalateAfterMinutes())).isAfter(now)) {
            return;
        }
        dispatch(toView(event), policy, true);
        event.setEscalatedAt(now);
        event.setLastNotifiedAt(now);
        eventMapper.updateById(event);
        log.info("告警升级通知 alarmId={} policyId={}", event.getId(), policy.getId());
    }

    private void dispatch(AlarmEventView event, AlarmNotifyPolicyEntity policy, boolean escalated) {
        List<Map<String, Object>> specs = policy == null || policy.getChannels() == null
                || policy.getChannels().isEmpty() ? List.of(Map.of("kind", InAppNotificationChannel.KIND))
                : policy.getChannels();
        String policyName = policy == null ? "默认站内通知" : policy.getName();
        for (Map<String, Object> spec : specs) {
            Object rawKind = spec.get("kind");
            if (rawKind == null) {
                continue;
            }
            NotificationChannel channel = channels.get(String.valueOf(rawKind));
            if (channel == null) {
                log.warn("未知的通知渠道 kind={} policy={}", rawKind, policyName);
                continue;
            }
            try {
                channel.send(new NotificationMessage(event, policyName, escalated, targets(spec.get("targets"))));
            } catch (RuntimeException ex) {
                log.warn("通知渠道发送失败 channel={} alarmId={}", channel.kind(), event.id(), ex);
            }
        }
    }

    private AlarmNotifyPolicyEntity policy(Long policyId) {
        if (policyId == null) {
            return null;
        }
        return TenantIgnore.call(() -> policyMapper.selectOne(Wrappers.lambdaQuery(AlarmNotifyPolicyEntity.class)
                .eq(AlarmNotifyPolicyEntity::getId, policyId)
                .eq(AlarmNotifyPolicyEntity::getDeleted, false)));
    }

    @SuppressWarnings("unchecked")
    private static List<String> targets(Object raw) {
        if (!(raw instanceof List<?> list)) {
            return List.of();
        }
        return list.stream().filter(value -> value != null).map(String::valueOf).toList();
    }

    private static AlarmEventView toView(AlarmEventEntity entity) {
        return new AlarmEventView(entity.getId(), entity.getProjectId(), entity.getRuleId(),
                entity.getPointId(), entity.getEquipId(), entity.getSpaceId(), entity.getGatewayId(),
                entity.getLevel() == null ? 3 : entity.getLevel(), entity.getStatus(),
                entity.getTriggerValue(), entity.getTriggeredAt(), entity.getClearedAt(),
                entity.getAckedAt(), entity.getAckedBy(), entity.getClosedAt(), entity.getSuppressedBy(),
                entity.getOccurrenceCount() == null ? 1 : entity.getOccurrenceCount(),
                entity.getSource(), entity.getNote(), entity.getAckNote(), entity.getRuleName(),
                entity.getPointName());
    }
}
