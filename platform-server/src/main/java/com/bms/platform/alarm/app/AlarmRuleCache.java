package com.bms.platform.alarm.app;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.bms.platform.alarm.domain.RuleParams;
import com.bms.platform.alarm.infra.entity.AlarmRuleEntity;
import com.bms.platform.alarm.infra.mapper.AlarmRuleMapper;
import com.bms.platform.asset.api.AlarmPointLookup;
import com.bms.platform.asset.api.AlarmPointRef;
import com.bms.platform.shared.tenant.TenantIgnore;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 告警规则编译缓存：把语义选择器解析成具体点位，供事件消费与定时扫描使用。
 *
 * <p>选择器在缓存刷新时重新解析，因此新增设备/点位后规则自动生效（domain-model 9.1）。
 * 每个项目独立刷新，避免一个项目的规则变化影响其它项目。
 */
@Service
public class AlarmRuleCache {

    private static final Logger log = LoggerFactory.getLogger(AlarmRuleCache.class);

    private final AlarmRuleMapper ruleMapper;

    private final AlarmPointLookup pointLookup;

    private final long refreshMillis;

    private final Map<Long, ProjectRules> projects = new ConcurrentHashMap<>();

    public AlarmRuleCache(AlarmRuleMapper ruleMapper, AlarmPointLookup pointLookup,
            com.bms.platform.alarm.infra.AlarmProperties properties) {
        this.ruleMapper = ruleMapper;
        this.pointLookup = pointLookup;
        this.refreshMillis = properties.getRuleRefresh().toMillis();
    }

    /** 有启用规则的项目；用于事件消费者与定时扫描。 */
    public Set<Long> projects() {
        return TenantIgnore.call(() -> {
            List<AlarmRuleEntity> rules = ruleMapper.selectList(Wrappers.lambdaQuery(AlarmRuleEntity.class)
                    .select(AlarmRuleEntity::getProjectId)
                    .eq(AlarmRuleEntity::getEnabled, true)
                    .eq(AlarmRuleEntity::getDeleted, false));
            Set<Long> ids = new LinkedHashSet<>();
            for (AlarmRuleEntity rule : rules) {
                ids.add(rule.getProjectId());
            }
            return ids;
        });
    }

    /** 项目内所有已编译规则（含匹配点位）。 */
    public List<CompiledRule> rules(long projectId) {
        ProjectRules cached = projects.computeIfAbsent(projectId, id -> new ProjectRules());
        Instant now = Instant.now();
        if (cached.loadedAt == null || now.isAfter(cached.loadedAt.plusMillis(refreshMillis))) {
            synchronized (cached) {
                if (cached.loadedAt == null || now.isAfter(cached.loadedAt.plusMillis(refreshMillis))) {
                    load(projectId, cached, now);
                }
            }
        }
        return cached.rules;
    }

    /** 命中该点位的规则（事件消费的热路径）。 */
    public List<CompiledRule> rulesForPoint(long projectId, long pointId) {
        ProjectRules cached = projects.computeIfAbsent(projectId, id -> new ProjectRules());
        rules(projectId);
        return cached.byPoint.getOrDefault(pointId, List.of());
    }

    public void invalidate(long projectId) {
        projects.remove(projectId);
    }

    private void load(long projectId, ProjectRules cached, Instant now) {
        List<AlarmRuleEntity> entities;
        try {
            entities = TenantIgnore.call(() -> ruleMapper.selectList(Wrappers.lambdaQuery(AlarmRuleEntity.class)
                    .eq(AlarmRuleEntity::getProjectId, projectId)
                    .eq(AlarmRuleEntity::getEnabled, true)
                    .eq(AlarmRuleEntity::getDeleted, false)));
        } catch (RuntimeException ex) {
            log.warn("加载告警规则失败 projectId={}", projectId, ex);
            return;
        }
        List<CompiledRule> compiled = new ArrayList<>();
        Map<Long, List<CompiledRule>> byPoint = new HashMap<>();
        for (AlarmRuleEntity entity : entities) {
            RuleParams params;
            try {
                params = RuleParams.parse(entity.getRuleType(), entity.getParams());
            } catch (IllegalArgumentException ex) {
                log.warn("告警规则参数非法，已跳过 ruleId={} reason={}", entity.getId(), ex.getMessage());
                continue;
            }
            Map<Long, AlarmPointRef> points = resolvePoints(projectId, entity);
            if (points.isEmpty()) {
                continue;
            }
            CompiledRule rule = new CompiledRule(entity, params, points);
            compiled.add(rule);
            for (Long pointId : points.keySet()) {
                byPoint.computeIfAbsent(pointId, id -> new ArrayList<>()).add(rule);
            }
        }
        cached.rules = List.copyOf(compiled);
        cached.byPoint = byPoint;
        cached.loadedAt = now;
        log.debug("告警规则缓存已刷新 projectId={} rules={} points={}", projectId, compiled.size(), byPoint.size());
    }

    private Map<Long, AlarmPointRef> resolvePoints(long projectId, AlarmRuleEntity entity) {
        Map<Long, AlarmPointRef> result = new LinkedHashMap<>();
        if ("POINT".equals(entity.getScopeKind())) {
            if (entity.getPointId() == null) {
                return result;
            }
            pointLookup.find(projectId, entity.getPointId())
                    .ifPresent(point -> result.put(point.id(), point));
            return result;
        }
        for (AlarmPointRef point : pointLookup.match(projectId, entity.getSelector())) {
            result.put(point.id(), point);
        }
        return result;
    }

    private static final class ProjectRules {

        private volatile List<CompiledRule> rules = List.of();

        private volatile Map<Long, List<CompiledRule>> byPoint = Map.of();

        private volatile Instant loadedAt;
    }

    /**
     * 编译后的规则。
     */
    public record CompiledRule(AlarmRuleEntity rule, RuleParams params, Map<Long, AlarmPointRef> points) {
    }
}
