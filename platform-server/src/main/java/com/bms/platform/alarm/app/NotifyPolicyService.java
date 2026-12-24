package com.bms.platform.alarm.app;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.bms.platform.alarm.api.AlarmErrorCode;
import com.bms.platform.alarm.app.view.NotifyPolicyView;
import com.bms.platform.alarm.infra.entity.AlarmNotifyPolicyEntity;
import com.bms.platform.alarm.infra.mapper.AlarmNotifyPolicyMapper;
import com.bms.platform.iam.api.AuditTrail;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.id.SnowflakeIdGenerator;
import com.bms.platform.shared.tenant.TenantIgnore;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 通知策略管理（contracts/openapi/alarm.yaml 的 NotifyPolicy）：
 * 渠道通过 {@link NotificationChannel} 适配器扩展。
 */
@Service
public class NotifyPolicyService {

    private static final Set<String> KINDS = Set.of("IN_APP", "SMS", "WECOM", "DINGTALK");

    private final AlarmNotifyPolicyMapper policyMapper;

    private final SnowflakeIdGenerator idGenerator;

    private final AuditTrail auditTrail;

    public NotifyPolicyService(AlarmNotifyPolicyMapper policyMapper, SnowflakeIdGenerator idGenerator,
            AuditTrail auditTrail) {
        this.policyMapper = policyMapper;
        this.idGenerator = idGenerator;
        this.auditTrail = auditTrail;
    }

    public List<NotifyPolicyView> list(long projectId) {
        return TenantIgnore.call(() -> policyMapper.selectList(Wrappers.lambdaQuery(AlarmNotifyPolicyEntity.class)
                        .eq(AlarmNotifyPolicyEntity::getProjectId, projectId)
                        .eq(AlarmNotifyPolicyEntity::getDeleted, false)
                        .orderByDesc(AlarmNotifyPolicyEntity::getCreatedAt)))
                .stream().map(NotifyPolicyService::toView).toList();
    }

    @Transactional
    public NotifyPolicyView create(long projectId, long userId, NotifyPolicyUpsertCommand command) {
        validate(command);
        AlarmNotifyPolicyEntity entity = new AlarmNotifyPolicyEntity();
        entity.setId(idGenerator.nextId());
        entity.setProjectId(projectId);
        entity.setCreatedBy(userId);
        entity.setDeleted(false);
        apply(entity, command);
        policyMapper.insert(entity);
        auditTrail.record("alm:notify:create", "POST /api/v1/notify-policies",
                Map.of("policyId", entity.getId(), "name", entity.getName()));
        return toView(entity);
    }

    @Transactional
    public NotifyPolicyView update(long projectId, long userId, long id, NotifyPolicyUpsertCommand command) {
        AlarmNotifyPolicyEntity entity = require(projectId, id);
        validate(command);
        entity.setUpdatedBy(userId);
        apply(entity, command);
        policyMapper.updateById(entity);
        auditTrail.record("alm:notify:update", "PUT /api/v1/notify-policies/" + id,
                Map.of("policyId", id, "name", entity.getName()));
        return toView(entity);
    }

    @Transactional
    public void delete(long projectId, long userId, long id) {
        AlarmNotifyPolicyEntity entity = require(projectId, id);
        entity.setDeleted(true);
        entity.setEnabled(false);
        entity.setUpdatedBy(userId);
        entity.setUpdatedAt(OffsetDateTime.now());
        policyMapper.updateById(entity);
        auditTrail.record("alm:notify:delete", "DELETE /api/v1/notify-policies/" + id,
                Map.of("policyId", id));
    }

    private void validate(NotifyPolicyUpsertCommand command) {
        if (command.name() == null || command.name().isBlank() || command.name().length() > 128) {
            throw invalid("策略名称不能为空且不超过 128 字");
        }
        if (command.channels() == null || command.channels().isEmpty()) {
            throw invalid("通知渠道不能为空");
        }
        for (Map<String, Object> channel : command.channels()) {
            Object kind = channel.get("kind");
            if (kind == null || !KINDS.contains(String.valueOf(kind))) {
                throw invalid("通知渠道 kind 只能是 IN_APP/SMS/WECOM/DINGTALK");
            }
            Object targets = channel.get("targets");
            if (targets != null && !(targets instanceof List<?>)) {
                throw invalid("通知渠道 targets 必须是数组");
            }
        }
        if (command.escalateAfterMinutes() != null && command.escalateAfterMinutes() < 1) {
            throw invalid("escalateAfterMinutes 至少 1 分钟");
        }
    }

    private void apply(AlarmNotifyPolicyEntity entity, NotifyPolicyUpsertCommand command) {
        entity.setName(command.name().trim());
        entity.setChannels(new ArrayList<>(command.channels()));
        entity.setEscalateAfterMinutes(command.escalateAfterMinutes());
        entity.setEnabled(command.enabled() == null || command.enabled());
        entity.setUpdatedAt(OffsetDateTime.now());
    }

    private AlarmNotifyPolicyEntity require(long projectId, long id) {
        AlarmNotifyPolicyEntity entity = TenantIgnore.call(() -> policyMapper.selectOne(
                Wrappers.lambdaQuery(AlarmNotifyPolicyEntity.class)
                        .eq(AlarmNotifyPolicyEntity::getId, id)
                        .eq(AlarmNotifyPolicyEntity::getProjectId, projectId)
                        .eq(AlarmNotifyPolicyEntity::getDeleted, false)));
        if (entity == null) {
            throw new BizException(AlarmErrorCode.POLICY_NOT_FOUND, "通知策略不存在");
        }
        return entity;
    }

    private static NotifyPolicyView toView(AlarmNotifyPolicyEntity entity) {
        return new NotifyPolicyView(entity.getId(), entity.getProjectId(), entity.getName(),
                entity.getChannels() == null ? List.of() : entity.getChannels(),
                entity.getEscalateAfterMinutes(), !Boolean.FALSE.equals(entity.getEnabled()),
                entity.getCreatedAt(), entity.getUpdatedAt());
    }

    private static BizException invalid(String message) {
        return new BizException(AlarmErrorCode.NOTIFY_INVALID, message);
    }
}
