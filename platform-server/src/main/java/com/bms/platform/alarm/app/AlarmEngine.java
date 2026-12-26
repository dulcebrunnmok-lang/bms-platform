package com.bms.platform.alarm.app;

import com.bms.platform.alarm.domain.AlarmRuleType;
import com.bms.platform.alarm.domain.ConditionResult;
import com.bms.platform.alarm.domain.RuleCondition;
import com.bms.platform.alarm.infra.AlarmProperties;
import com.bms.platform.alarm.infra.entity.AlarmEventEntity;
import com.bms.platform.asset.api.AlarmPointLookup;
import com.bms.platform.asset.api.AlarmPointRef;
import com.bms.platform.asset.api.GatewayRef;
import com.bms.platform.asset.api.GatewayRefLookup;
import com.bms.platform.realtime.api.CurrentValue;
import com.bms.platform.realtime.api.CurrentValueLookup;
import com.bms.platform.shared.tenant.TenantContext;
import java.time.OffsetDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * 告警引擎（M07）：消费变化事件，按规则产生/恢复告警。
 *
 * <p>规则条件：HIGH / LOW / STATE / ROC 由事件驱动；COMM 由定时扫描兜底（心跳丢失不会产生事件）。
 * 网关离线时只产生 1 条网关告警，其下点位告警被抑制（父告警 {@code suppressedBy}）。
 */
@Service
public class AlarmEngine {

    private static final Logger log = LoggerFactory.getLogger(AlarmEngine.class);

    private static final int GATEWAY_OFFLINE_LEVEL = 2;

    private final AlarmRuleCache ruleCache;

    private final AlarmEventService eventService;

    private final AlarmShelfService shelfService;

    private final CurrentValueLookup currentValueLookup;

    private final GatewayRefLookup gatewayRefLookup;

    private final GatewayStatusSource gatewayStatusSource;

    private final AlarmProperties properties;

    private final Map<RulePointKey, EngineState> states = new ConcurrentHashMap<>();

    public AlarmEngine(AlarmRuleCache ruleCache, AlarmEventService eventService, AlarmShelfService shelfService,
            CurrentValueLookup currentValueLookup,
            GatewayRefLookup gatewayRefLookup, GatewayStatusSource gatewayStatusSource,
            AlarmProperties properties) {
        this.ruleCache = ruleCache;
        this.eventService = eventService;
        this.shelfService = shelfService;
        this.currentValueLookup = currentValueLookup;
        this.gatewayRefLookup = gatewayRefLookup;
        this.gatewayStatusSource = gatewayStatusSource;
        this.properties = properties;
    }

    /** 重启后从数据库恢复活动告警索引，避免重复产生同一条告警。 */
    @EventListener(ApplicationReadyEvent.class)
    public void rebuildActiveState() {
        if (!properties.isEnabled()) {
            return;
        }
        try {
            for (AlarmEventEntity event : eventService.allActive()) {
                if (event.getRuleId() == null || event.getRuleId() == 0L) {
                    continue;
                }
                EngineState state = state(event.getRuleId(), event.getPointId());
                state.eventId = event.getId();
            }
        } catch (RuntimeException ex) {
            log.warn("恢复活动告警状态失败", ex);
        }
    }

    /** 处理一条点位变化事件。 */
    public void onChange(long projectId, PointChangeEvent change) {
        if (!properties.isEnabled()) {
            return;
        }
        List<AlarmRuleCache.CompiledRule> rules = ruleCache.rulesForPoint(projectId, change.pointId());
        if (rules.isEmpty()) {
            return;
        }
        long now = change.tsMillis() > 0 ? change.tsMillis() : System.currentTimeMillis();
        for (AlarmRuleCache.CompiledRule rule : rules) {
            AlarmPointRef point = rule.points().get(change.pointId());
            if (point == null) {
                continue;
            }
            EngineState state = state(rule.rule().getId(), point.id());
            ConditionResult result = RuleCondition.evaluate(rule.rule().getRuleType(), rule.params(),
                    change.value(), change.quality(), state.lastValue, state.lastTsMillis, now);
            apply(rule, point, state, result, change.value(), now);
            if (change.value() != null) {
                state.lastValue = change.value();
                state.lastTsMillis = now;
            }
        }
    }

    /** 通讯中断扫描：超过 commTimeoutS 未更新或质量码标记通讯失败。 */
    @Scheduled(fixedDelayString = "${bms.alarm.comm-scan-ms:10000}")
    public void scanComm() {
        if (!properties.isEnabled()) {
            return;
        }
        long now = System.currentTimeMillis();
        for (Long projectId : ruleCache.projects()) {
            // 定时任务没有请求上下文，按项目建立上下文后再查库。
            try (TenantContext.Scope ignored = TenantContext.useProject(projectId)) {
                for (AlarmRuleCache.CompiledRule rule : ruleCache.rules(projectId)) {
                    if (rule.rule().getRuleType() != AlarmRuleType.COMM) {
                        continue;
                    }
                    Set<Long> pointIds = new HashSet<>(rule.points().keySet());
                    Map<Long, CurrentValue> values = currentValueLookup.read(pointIds);
                    for (AlarmPointRef point : rule.points().values()) {
                        CurrentValue value = values.get(point.id());
                        long timeoutMillis = rule.params().commTimeoutOrDefault() * 1000L;
                        boolean stale = value == null || now - value.tsMillis() > timeoutMillis;
                        int quality = value == null ? 0x0002 : value.quality();
                        ConditionResult result = stale || RuleCondition.commFailed(quality)
                                ? ConditionResult.ALARM : ConditionResult.CLEAR;
                        EngineState state = state(rule.rule().getId(), point.id());
                        apply(rule, point, state, result, value == null ? null : value.value(), now);
                    }
                }
            }
        }
    }

    /** 网关在线状态扫描：离线只产生 1 条网关告警，并抑制其下点位告警。 */
    @Scheduled(fixedDelayString = "${bms.alarm.gateway-scan-ms:10000}")
    public void scanGateways() {
        if (!properties.isEnabled()) {
            return;
        }
        for (Long projectId : ruleCache.projects()) {
            try (TenantContext.Scope ignored = TenantContext.useProject(projectId)) {
                for (GatewayRef gateway : gatewayRefLookup.listEnabled(projectId)) {
                    Optional<Boolean> online = gatewayStatusSource.online(gateway.id());
                    if (online.isEmpty()) {
                        continue;
                    }
                    Optional<AlarmEventEntity> active =
                            eventService.findActiveGatewayAlarm(projectId, gateway.id());
                    if (!online.get()) {
                        if (active.isEmpty()) {
                            var view = eventService.raise(new RaiseAlarmCommand(projectId,
                                    AlarmEventService.GATEWAY_OFFLINE_RULE_ID, 0L, null, null,
                                    gateway.id(), GATEWAY_OFFLINE_LEVEL, "网关离线", gateway.name(), null,
                                    "RULE", null,
                                    "网关离线：" + gateway.code() + " " + gateway.name()));
                            active = eventService.findActiveGatewayAlarm(projectId, gateway.id());
                            log.info("网关离线告警 projectId={} gatewayId={} alarmId={}", projectId,
                                    gateway.id(), view.id());
                        }
                        active.ifPresent(event -> eventService.suppressUnderGateway(projectId,
                                gateway.id(), event.getId()));
                    } else {
                        active.ifPresent(event -> eventService.clear(event.getId()));
                    }
                }
            }
        }
    }

    private void apply(AlarmRuleCache.CompiledRule rule, AlarmPointRef point, EngineState state,
            ConditionResult result, Double value, long nowMillis) {
        long now = nowMillis;
        switch (result) {
            case ALARM -> {
                if (state.conditionSinceMillis == 0L) {
                    state.conditionSinceMillis = now;
                }
                if (state.eventId != null) {
                    eventService.merge(state.eventId, value);
                    return;
                }
                long required = rule.params().durationS() * 1000L;
                if (now - state.conditionSinceMillis < required) {
                    return;
                }
                if (shelfService.isShelved(rule.rule().getProjectId(), point.id(), point.equipId(),
                        OffsetDateTime.now())) {
                    return;
                }
                Optional<AlarmEventEntity> gatewayAlarm = point.gatewayId() == null
                        ? Optional.empty()
                        : eventService.findActiveGatewayAlarm(rule.rule().getProjectId(), point.gatewayId());
                if (gatewayAlarm.isPresent()) {
                    // 父告警（网关离线）抑制：不再为每个点位产生告警。
                    state.suppressedBy = gatewayAlarm.get().getId();
                    return;
                }
                var event = eventService.raise(new RaiseAlarmCommand(rule.rule().getProjectId(),
                        rule.rule().getId(), point.id(), point.equipId(), point.spaceId(), point.gatewayId(),
                        rule.rule().getLevel(), rule.rule().getName(), point.name(), value, "RULE", null,
                        null));
                state.eventId = event.id();
                state.suppressedBy = null;
            }
            case CLEAR -> {
                state.conditionSinceMillis = 0L;
                if (state.eventId != null) {
                    eventService.clear(state.eventId);
                    state.eventId = null;
                }
                state.suppressedBy = null;
            }
            case HOLD -> {
                if (state.eventId == null) {
                    state.conditionSinceMillis = 0L;
                }
            }
        }
    }

    private EngineState state(long ruleId, long pointId) {
        return states.computeIfAbsent(new RulePointKey(ruleId, pointId), key -> new EngineState());
    }

    private record RulePointKey(long ruleId, long pointId) {
    }

    /** 引擎内存状态：条件起始时间、活动事件与 ROC 上一样本。 */
    private static final class EngineState {

        private long conditionSinceMillis;

        private Long eventId;

        private Long suppressedBy;

        private Double lastValue;

        private Long lastTsMillis;
    }
}
