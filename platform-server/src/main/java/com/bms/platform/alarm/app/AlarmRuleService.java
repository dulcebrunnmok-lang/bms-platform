package com.bms.platform.alarm.app;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.bms.platform.alarm.api.AlarmErrorCode;
import com.bms.platform.alarm.app.view.AlarmRuleView;
import com.bms.platform.alarm.app.view.RulePreviewView;
import com.bms.platform.alarm.domain.RuleParams;
import com.bms.platform.alarm.infra.entity.AlarmRuleEntity;
import com.bms.platform.alarm.infra.mapper.AlarmRuleMapper;
import com.bms.platform.asset.api.AlarmPointLookup;
import com.bms.platform.asset.api.AlarmPointRef;
import com.bms.platform.iam.api.AuditTrail;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.id.SnowflakeIdGenerator;
import com.bms.platform.shared.tenant.TenantIgnore;
import com.bms.platform.shared.web.PageParams;
import com.bms.platform.shared.web.PageResult;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 告警规则管理与语义选择器预览（contracts/openapi/alarm.yaml）。
 */
@Service
public class AlarmRuleService {

    private final AlarmRuleMapper ruleMapper;

    private final AlarmPointLookup pointLookup;

    private final AlarmRuleCache ruleCache;

    private final SnowflakeIdGenerator idGenerator;

    private final AuditTrail auditTrail;

    public AlarmRuleService(AlarmRuleMapper ruleMapper, AlarmPointLookup pointLookup,
            AlarmRuleCache ruleCache, SnowflakeIdGenerator idGenerator, AuditTrail auditTrail) {
        this.ruleMapper = ruleMapper;
        this.pointLookup = pointLookup;
        this.ruleCache = ruleCache;
        this.idGenerator = idGenerator;
        this.auditTrail = auditTrail;
    }

    public PageResult<AlarmRuleView> list(long projectId, PageParams params, Boolean enabled, String ruleType) {
        var wrapper = Wrappers.lambdaQuery(AlarmRuleEntity.class)
                .eq(AlarmRuleEntity::getProjectId, projectId)
                .eq(AlarmRuleEntity::getDeleted, false);
        if (enabled != null) {
            wrapper.eq(AlarmRuleEntity::getEnabled, enabled);
        }
        if (ruleType != null && !ruleType.isBlank()) {
            wrapper.eq(AlarmRuleEntity::getRuleType, ruleType);
        }
        wrapper.orderByDesc(AlarmRuleEntity::getCreatedAt);
        IPage<AlarmRuleEntity> page = ruleMapper.selectPage(new Page<>(params.page(), params.size()), wrapper);
        List<AlarmRuleView> items = page.getRecords().stream().map(this::toView).toList();
        return new PageResult<>(items, page.getTotal(), params.page(), params.size());
    }

    public AlarmRuleView get(long projectId, long id) {
        return toView(require(projectId, id));
    }

    @Transactional
    public AlarmRuleView create(long projectId, long userId, RuleUpsertCommand command) {
        validate(projectId, command);
        AlarmRuleEntity entity = new AlarmRuleEntity();
        entity.setId(idGenerator.nextId());
        entity.setProjectId(projectId);
        entity.setCreatedBy(userId);
        entity.setVersion(0);
        entity.setDeleted(false);
        apply(entity, command);
        ruleMapper.insert(entity);
        ruleCache.invalidate(projectId);
        auditTrail.record("alm:rule:create", "POST /api/v1/alarm-rules",
                Map.of("ruleId", entity.getId(), "name", entity.getName()));
        return toView(entity);
    }

    @Transactional
    public AlarmRuleView update(long projectId, long userId, long id, RuleUpsertCommand command) {
        AlarmRuleEntity entity = require(projectId, id);
        if (command.version() != null && command.version() != entity.getVersion()) {
            throw new BizException(AlarmErrorCode.VERSION_CONFLICT, "规则已被他人修改，请刷新后重试");
        }
        validate(projectId, command);
        entity.setUpdatedBy(userId);
        entity.setVersion(entity.getVersion() == null ? 1 : entity.getVersion() + 1);
        apply(entity, command);
        ruleMapper.updateById(entity);
        ruleCache.invalidate(projectId);
        auditTrail.record("alm:rule:update", "PUT /api/v1/alarm-rules/" + id,
                Map.of("ruleId", id, "name", entity.getName()));
        return toView(entity);
    }

    @Transactional
    public void delete(long projectId, long userId, long id) {
        AlarmRuleEntity entity = require(projectId, id);
        entity.setDeleted(true);
        entity.setEnabled(false);
        entity.setUpdatedBy(userId);
        entity.setUpdatedAt(OffsetDateTime.now());
        ruleMapper.updateById(entity);
        ruleCache.invalidate(projectId);
        auditTrail.record("alm:rule:delete", "DELETE /api/v1/alarm-rules/" + id, Map.of("ruleId", id));
    }

    /** 语义选择器预览：返回当前匹配的点位（新增设备后再次预览即可看到新点位）。 */
    public RulePreviewView preview(long projectId, long id) {
        AlarmRuleEntity entity = require(projectId, id);
        List<AlarmPointRef> points = "POINT".equals(entity.getScopeKind())
                ? pointLookup.find(projectId, entity.getPointId()).stream().toList()
                : pointLookup.match(projectId, entity.getSelector());
        List<RulePreviewView.MatchedPoint> items = points.stream()
                .map(point -> new RulePreviewView.MatchedPoint(point.id(), point.code(),
                        point.semanticKey(), point.equipId()))
                .toList();
        return new RulePreviewView(entity.getId(), items.size(), items);
    }

    private void validate(long projectId, RuleUpsertCommand command) {
        if (command.name() == null || command.name().isBlank() || command.name().length() > 128) {
            throw invalid("规则名称不能为空且不超过 128 字");
        }
        if (command.level() < 1 || command.level() > 4) {
            throw invalid("告警级别必须在 1~4 之间");
        }
        if (!"POINT".equals(command.scopeKind()) && !"SELECTOR".equals(command.scopeKind())) {
            throw invalid("scopeKind 只能是 POINT 或 SELECTOR");
        }
        if ("POINT".equals(command.scopeKind())) {
            if (command.pointId() == null) {
                throw invalid("POINT 规则必须指定 pointId");
            }
            if (pointLookup.find(projectId, command.pointId()).isEmpty()) {
                throw invalid("pointId 对应的点位不存在");
            }
        } else if (command.selector() == null || command.selector().isEmpty()) {
            throw invalid("SELECTOR 规则必须提供 selector");
        }
        try {
            RuleParams.parse(command.ruleType(), command.params());
        } catch (IllegalArgumentException ex) {
            throw invalid(ex.getMessage());
        }
    }

    private void apply(AlarmRuleEntity entity, RuleUpsertCommand command) {
        entity.setName(command.name().trim());
        entity.setScopeKind(command.scopeKind());
        entity.setPointId("POINT".equals(command.scopeKind()) ? command.pointId() : null);
        entity.setSelector("SELECTOR".equals(command.scopeKind()) ? command.selector() : null);
        entity.setRuleType(command.ruleType());
        entity.setParams(command.params() == null ? Map.of() : command.params());
        entity.setLevel(command.level());
        entity.setNotifyPolicyId(command.notifyPolicyId());
        entity.setEnabled(command.enabled());
        entity.setUpdatedAt(OffsetDateTime.now());
    }

    private AlarmRuleEntity require(long projectId, long id) {
        AlarmRuleEntity entity = TenantIgnore.call(() -> ruleMapper.selectOne(
                Wrappers.lambdaQuery(AlarmRuleEntity.class)
                        .eq(AlarmRuleEntity::getId, id)
                        .eq(AlarmRuleEntity::getProjectId, projectId)
                        .eq(AlarmRuleEntity::getDeleted, false)));
        if (entity == null) {
            throw new BizException(AlarmErrorCode.RULE_NOT_FOUND, "告警规则不存在");
        }
        return entity;
    }

    private AlarmRuleView toView(AlarmRuleEntity entity) {
        int matched = "POINT".equals(entity.getScopeKind()) ? 1
                : pointLookup.match(entity.getProjectId(), entity.getSelector()).size();
        return new AlarmRuleView(entity.getId(), entity.getProjectId(), entity.getName(),
                entity.getScopeKind(), entity.getPointId(), entity.getSelector(), entity.getRuleType(),
                entity.getParams(), entity.getLevel() == null ? 3 : entity.getLevel(),
                entity.getNotifyPolicyId(), !Boolean.FALSE.equals(entity.getEnabled()), matched,
                entity.getVersion() == null ? 0 : entity.getVersion(), entity.getCreatedAt(),
                entity.getUpdatedAt());
    }

    private static BizException invalid(String message) {
        return new BizException(AlarmErrorCode.RULE_INVALID, message);
    }
}
