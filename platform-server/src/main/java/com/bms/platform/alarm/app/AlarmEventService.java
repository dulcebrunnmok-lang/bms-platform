package com.bms.platform.alarm.app;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.bms.platform.alarm.api.AlarmErrorCode;
import com.bms.platform.alarm.app.view.AlarmEventView;
import com.bms.platform.alarm.domain.AlarmStatus;
import com.bms.platform.alarm.infra.entity.AlarmEventEntity;
import com.bms.platform.alarm.infra.mapper.AlarmEventMapper;
import com.bms.platform.asset.api.SpaceSubtreeLookup;
import com.bms.platform.asset.api.SpaceVisibilityLookup;
import com.bms.platform.iam.api.AuditTrail;
import com.bms.platform.iam.api.DataScopeService;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.id.SnowflakeIdGenerator;
import com.bms.platform.shared.tenant.TenantIgnore;
import com.bms.platform.shared.web.CursorSlice;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
/**
 * 告警事件的生命周期（domain-model 9.2）：
 * 产生、合并、恢复、确认、关闭，以及活动/历史查询。
 */
@Service
public class AlarmEventService {

    private static final Logger log = LoggerFactory.getLogger(AlarmEventService.class);

    /** 平台内置“网关离线”告警的 ruleId。 */
    public static final long GATEWAY_OFFLINE_RULE_ID = 0L;

    private final AlarmEventMapper eventMapper;

    private final SnowflakeIdGenerator idGenerator;

    private final AuditTrail auditTrail;

    private final DataScopeService dataScopeService;

    private final SpaceVisibilityLookup spaceVisibilityLookup;

    private final SpaceSubtreeLookup spaceSubtreeLookup;

    private final com.bms.platform.alarm.infra.mapper.AlarmRuleMapper ruleMapper;

    private final AlarmNotificationService notificationService;

    public AlarmEventService(AlarmEventMapper eventMapper, SnowflakeIdGenerator idGenerator,
            AuditTrail auditTrail, DataScopeService dataScopeService,
            SpaceVisibilityLookup spaceVisibilityLookup, SpaceSubtreeLookup spaceSubtreeLookup,
            com.bms.platform.alarm.infra.mapper.AlarmRuleMapper ruleMapper,
            AlarmNotificationService notificationService) {
        this.eventMapper = eventMapper;
        this.idGenerator = idGenerator;
        this.auditTrail = auditTrail;
        this.dataScopeService = dataScopeService;
        this.spaceVisibilityLookup = spaceVisibilityLookup;
        this.spaceSubtreeLookup = spaceSubtreeLookup;
        this.ruleMapper = ruleMapper;
        this.notificationService = notificationService;
    }

    @Transactional
    public AlarmEventView raise(RaiseAlarmCommand command) {
        AlarmEventEntity entity = new AlarmEventEntity();
        entity.setId(idGenerator.nextId());
        entity.setProjectId(command.projectId());
        entity.setRuleId(command.ruleId());
        entity.setPointId(command.pointId());
        entity.setEquipId(command.equipId());
        entity.setSpaceId(command.spaceId());
        entity.setGatewayId(command.gatewayId());
        entity.setLevel(command.level());
        entity.setStatus(AlarmStatus.ACTIVE_UNACK);
        entity.setTriggerValue(command.triggerValue());
        entity.setTriggeredAt(OffsetDateTime.now());
        entity.setOccurrenceCount(1);
        entity.setSource(command.source() == null ? "RULE" : command.source());
        entity.setSuppressedBy(command.suppressedBy());
        entity.setNote(command.note());
        entity.setRuleName(command.ruleName());
        entity.setPointName(command.pointName());
        if (command.ruleId() > 0) {
            // 引擎在后台线程触发，没有请求头项目上下文，必须显式豁免多租户条件。
            var rule = TenantIgnore.call(() -> ruleMapper.selectById(command.ruleId()));
            if (rule != null) {
                entity.setNotifyPolicyId(rule.getNotifyPolicyId());
            }
        }
        eventMapper.insert(entity);
        try {
            notificationService.onRaised(entity);
        } catch (RuntimeException ex) {
            log.warn("告警通知失败 alarmId={}", entity.getId(), ex);
        }
        return toView(entity);
    }

    /** 合并：同一规则同一点位在活动期间再次触发，只累加次数并刷新触发值。 */
    public void merge(long eventId, Double triggerValue) {
        AlarmEventEntity entity = TenantIgnore.call(() -> eventMapper.selectById(eventId));
        if (entity == null || !entity.getStatus().active()) {
            return;
        }
        entity.setOccurrenceCount((entity.getOccurrenceCount() == null ? 1 : entity.getOccurrenceCount()) + 1);
        entity.setTriggerValue(triggerValue);
        eventMapper.updateById(entity);
    }

    public void clear(long eventId) {
        AlarmEventEntity entity = TenantIgnore.call(() -> eventMapper.selectById(eventId));
        if (entity == null || !entity.getStatus().active()) {
            return;
        }
        entity.setStatus(AlarmStatus.CLEARED_UNACK);
        entity.setClearedAt(OffsetDateTime.now());
        eventMapper.updateById(entity);
    }

    /** 网关恢复：清除网关告警并解除其抑制的告警（被抑制告警仍按自身规则恢复）。 */
    public void suppressUnderGateway(long projectId, long gatewayId, long gatewayAlarmId) {
        List<AlarmEventEntity> events = TenantIgnore.call(() -> eventMapper.selectList(
                Wrappers.lambdaQuery(AlarmEventEntity.class)
                        .eq(AlarmEventEntity::getProjectId, projectId)
                        .eq(AlarmEventEntity::getGatewayId, gatewayId)
                        .in(AlarmEventEntity::getStatus, AlarmStatus.ACTIVE_UNACK, AlarmStatus.ACTIVE_ACK)
                        .isNull(AlarmEventEntity::getSuppressedBy)));
        for (AlarmEventEntity event : events) {
            event.setSuppressedBy(gatewayAlarmId);
            eventMapper.updateById(event);
        }
    }

    public Optional<AlarmEventEntity> findActiveGatewayAlarm(long projectId, long gatewayId) {
        return TenantIgnore.call(() -> {
            List<AlarmEventEntity> events = eventMapper.selectList(Wrappers.lambdaQuery(AlarmEventEntity.class)
                    .eq(AlarmEventEntity::getProjectId, projectId)
                    .eq(AlarmEventEntity::getRuleId, GATEWAY_OFFLINE_RULE_ID)
                    .eq(AlarmEventEntity::getGatewayId, gatewayId)
                    .in(AlarmEventEntity::getStatus, AlarmStatus.ACTIVE_UNACK, AlarmStatus.ACTIVE_ACK)
                    .orderByDesc(AlarmEventEntity::getTriggeredAt)
                    .last("LIMIT 1"));
            return events.isEmpty() ? Optional.empty() : Optional.of(events.get(0));
        });
    }

    public Optional<AlarmEventEntity> findActive(long ruleId, long pointId) {
        return TenantIgnore.call(() -> {
            List<AlarmEventEntity> events = eventMapper.selectList(Wrappers.lambdaQuery(AlarmEventEntity.class)
                    .eq(AlarmEventEntity::getRuleId, ruleId)
                    .eq(AlarmEventEntity::getPointId, pointId)
                    .in(AlarmEventEntity::getStatus, AlarmStatus.ACTIVE_UNACK, AlarmStatus.ACTIVE_ACK)
                    .orderByDesc(AlarmEventEntity::getTriggeredAt)
                    .last("LIMIT 1"));
            return events.isEmpty() ? Optional.empty() : Optional.of(events.get(0));
        });
    }

    /** 启动时重建“当前活动告警”索引，保证重启后不重复产生告警。 */
    public List<AlarmEventEntity> allActive() {
        return TenantIgnore.call(() -> eventMapper.selectList(Wrappers.lambdaQuery(AlarmEventEntity.class)
                .in(AlarmEventEntity::getStatus, AlarmStatus.ACTIVE_UNACK, AlarmStatus.ACTIVE_ACK)));
    }

    /** 活动告警（已按数据权限过滤）。 */
    public List<AlarmEventView> active(long projectId, long userId, Integer level, Long equipId, Long spaceId) {
        var wrapper = Wrappers.lambdaQuery(AlarmEventEntity.class)
                .eq(AlarmEventEntity::getProjectId, projectId)
                .in(AlarmEventEntity::getStatus, AlarmStatus.ACTIVE_UNACK, AlarmStatus.ACTIVE_ACK);
        if (level != null) {
            wrapper.eq(AlarmEventEntity::getLevel, level);
        }
        if (equipId != null) {
            wrapper.eq(AlarmEventEntity::getEquipId, equipId);
        }
        if (spaceId != null) {
            List<Long> subtree = spaceSubtreeLookup.subtreeIds(projectId, spaceId);
            if (subtree.isEmpty()) {
                return List.of();
            }
            wrapper.in(AlarmEventEntity::getSpaceId, subtree);
        }
        if (!dataScopeService.canAccessWholeProject(userId, projectId)) {
            Set<Long> visible = Set.copyOf(spaceVisibilityLookup.visibleSpaceIds(projectId));
            if (visible.isEmpty()) {
                return List.of();
            }
            wrapper.in(AlarmEventEntity::getSpaceId, visible);
        }
        wrapper.orderByAsc(AlarmEventEntity::getLevel).orderByDesc(AlarmEventEntity::getTriggeredAt);
        return TenantIgnore.call(() -> eventMapper.selectList(wrapper)).stream()
                .map(AlarmEventService::toView).toList();
    }

    /** 历史告警（游标分页，按触发时间倒序；游标为事件 ID）。 */
    public CursorSlice<AlarmEventView> history(long projectId, long userId, String cursor, int size,
            Instant from, Instant to, String status, Long pointId) {
        int limit = Math.max(1, Math.min(size, 200));
        var wrapper = Wrappers.lambdaQuery(AlarmEventEntity.class)
                .eq(AlarmEventEntity::getProjectId, projectId);
        if (cursor != null && !cursor.isBlank()) {
            try {
                wrapper.lt(AlarmEventEntity::getId, Long.parseLong(cursor.trim()));
            } catch (NumberFormatException ex) {
                throw BizException.invalidArgument("cursor 不合法");
            }
        }
        if (from != null) {
            wrapper.ge(AlarmEventEntity::getTriggeredAt, from.atOffset(ZoneOffset.UTC));
        }
        if (to != null) {
            wrapper.le(AlarmEventEntity::getTriggeredAt, to.atOffset(ZoneOffset.UTC));
        }
        if (status != null && !status.isBlank()) {
            try {
                wrapper.eq(AlarmEventEntity::getStatus, AlarmStatus.valueOf(status));
            } catch (IllegalArgumentException ex) {
                throw BizException.invalidArgument("status 不合法");
            }
        }
        if (pointId != null) {
            wrapper.eq(AlarmEventEntity::getPointId, pointId);
        }
        if (!dataScopeService.canAccessWholeProject(userId, projectId)) {
            Set<Long> visible = Set.copyOf(spaceVisibilityLookup.visibleSpaceIds(projectId));
            if (visible.isEmpty()) {
                return new CursorSlice<>(List.of(), null);
            }
            wrapper.in(AlarmEventEntity::getSpaceId, visible);
        }
        wrapper.orderByDesc(AlarmEventEntity::getId).last("LIMIT " + (limit + 1));
        List<AlarmEventEntity> rows = TenantIgnore.call(() -> eventMapper.selectList(wrapper));
        boolean hasMore = rows.size() > limit;
        List<AlarmEventEntity> page = hasMore ? rows.subList(0, limit) : rows;
        String nextCursor = hasMore ? String.valueOf(page.get(page.size() - 1).getId()) : null;
        List<AlarmEventView> items = page.stream().map(AlarmEventService::toView).toList();
        return new CursorSlice<>(items, nextCursor);
    }

    public AlarmEventView get(long projectId, long id) {
        return toView(require(projectId, id));
    }

    @Transactional
    public AlarmEventView ack(long projectId, long userId, long id, String note) {
        AlarmEventEntity entity = require(projectId, id);
        if (entity.getStatus() == AlarmStatus.CLOSED) {
            throw new BizException(AlarmErrorCode.ALARM_ALREADY_CLOSED, "告警已关闭，不能重复处理");
        }
        if (entity.getStatus() == AlarmStatus.ACTIVE_UNACK) {
            entity.setStatus(AlarmStatus.ACTIVE_ACK);
            entity.setAckedAt(OffsetDateTime.now());
            entity.setAckedBy(userId);
        } else if (entity.getStatus() == AlarmStatus.CLEARED_UNACK) {
            entity.setAckedAt(entity.getAckedAt() == null ? OffsetDateTime.now() : entity.getAckedAt());
            entity.setAckedBy(entity.getAckedBy() == null ? userId : entity.getAckedBy());
            entity.setStatus(AlarmStatus.CLOSED);
            entity.setClosedAt(OffsetDateTime.now());
            entity.setClosedBy(userId);
        }
        if (note != null && !note.isBlank()) {
            entity.setAckNote(note.trim());
        }
        eventMapper.updateById(entity);
        auditTrail.record("alm:alarm:ack", "POST /api/v1/alarms/" + id + ":ack",
                Map.of("alarmId", id, "status", entity.getStatus().name()));
        return toView(entity);
    }

    @Transactional
    public AlarmEventView close(long projectId, long userId, long id, String note) {
        AlarmEventEntity entity = require(projectId, id);
        if (entity.getStatus() == AlarmStatus.CLOSED) {
            return toView(entity);
        }
        if (entity.getStatus().active()) {
            entity.setClearedAt(entity.getClearedAt() == null ? OffsetDateTime.now() : entity.getClearedAt());
        }
        entity.setStatus(AlarmStatus.CLOSED);
        entity.setClosedAt(OffsetDateTime.now());
        entity.setClosedBy(userId);
        if (note != null && !note.isBlank()) {
            entity.setAckNote(note.trim());
        }
        eventMapper.updateById(entity);
        auditTrail.record("alm:alarm:close", "POST /api/v1/alarms/" + id + ":close",
                Map.of("alarmId", id));
        return toView(entity);
    }

    /** 批量确认；返回成功与失败数量（失败的 ID 不影响其它告警）。 */
    @Transactional
    public BatchAckResult batchAck(long projectId, long userId, List<Long> ids, String note) {
        int succeeded = 0;
        List<Long> failed = new ArrayList<>();
        for (Long id : ids) {
            try {
                ack(projectId, userId, id, note);
                succeeded++;
            } catch (RuntimeException ex) {
                failed.add(id);
            }
        }
        return new BatchAckResult(succeeded, failed.size());
    }

    private AlarmEventEntity require(long projectId, long id) {
        AlarmEventEntity entity = TenantIgnore.call(() -> eventMapper.selectOne(
                Wrappers.lambdaQuery(AlarmEventEntity.class)
                        .eq(AlarmEventEntity::getId, id)
                        .eq(AlarmEventEntity::getProjectId, projectId)));
        if (entity == null) {
            throw new BizException(AlarmErrorCode.ALARM_NOT_FOUND, "告警事件不存在");
        }
        return entity;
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

    /**
     * 批量确认结果。
     */
    public record BatchAckResult(int succeeded, int failed) {
    }
}
