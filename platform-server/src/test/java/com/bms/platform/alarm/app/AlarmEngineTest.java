package com.bms.platform.alarm.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.bms.platform.alarm.app.view.AlarmEventView;
import com.bms.platform.alarm.domain.AlarmRuleType;
import com.bms.platform.alarm.domain.AlarmStatus;
import com.bms.platform.alarm.domain.RuleParams;
import com.bms.platform.alarm.infra.AlarmProperties;
import com.bms.platform.alarm.infra.entity.AlarmEventEntity;
import com.bms.platform.asset.api.AlarmPointRef;
import com.bms.platform.asset.api.GatewayRef;
import com.bms.platform.asset.api.GatewayRefLookup;
import com.bms.platform.realtime.api.CurrentValue;
import com.bms.platform.realtime.api.CurrentValueLookup;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

/**
 * T33 验收：事件驱动、死区/持续时间、网关离线父子抑制、通讯中断扫描。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AlarmEngineTest {

    private static final long PROJECT_ID = 1L;

    private static final long POINT_ID = 9101L;

    private static final long RULE_ID = 8001L;

    private static final long GATEWAY_ID = 501L;

    @Mock
    private AlarmRuleCache ruleCache;

    @Mock
    private AlarmEventService eventService;

    @Mock
    private AlarmShelfService shelfService;

    @Mock
    private CurrentValueLookup currentValueLookup;

    @Mock
    private GatewayRefLookup gatewayRefLookup;

    @Mock
    private GatewayStatusSource gatewayStatusSource;

    private AlarmEngine engine;

    private AlarmPointRef point;

    @BeforeEach
    void setUp() {
        AlarmProperties properties = new AlarmProperties();
        engine = new AlarmEngine(ruleCache, eventService, shelfService, currentValueLookup, gatewayRefLookup,
                gatewayStatusSource, properties);
        point = new AlarmPointRef(POINT_ID, PROJECT_ID, 700L, 10L, GATEWAY_ID, "SAT-1", "送风温度",
                "supply-air-temp-sensor", "DOUBLE", List.of());
        when(shelfService.isShelved(anyLong(), any(), any(), any())).thenReturn(false);
        when(eventService.findActiveGatewayAlarm(anyLong(), anyLong())).thenReturn(Optional.empty());
        when(eventService.raise(any())).thenReturn(view(555L));
    }

    @Test
    void highRule_shouldRaiseMergeAndClear() {
        CompiledRuleHolder holder = compile(AlarmRuleType.HIGH, Map.of("high", 30), 0);
        when(ruleCache.rulesForPoint(PROJECT_ID, POINT_ID)).thenReturn(List.of(holder.rule));

        engine.onChange(PROJECT_ID, new PointChangeEvent(POINT_ID, 31d, 1_000L, 0));
        verify(eventService, times(1)).raise(any());

        engine.onChange(PROJECT_ID, new PointChangeEvent(POINT_ID, 32d, 2_000L, 0));
        verify(eventService, times(1)).merge(eq(555L), eq(32d));

        engine.onChange(PROJECT_ID, new PointChangeEvent(POINT_ID, 20d, 3_000L, 0));
        verify(eventService, times(1)).clear(555L);
    }

    @Test
    void duration_shouldRequireContinuousCondition() {
        CompiledRuleHolder holder = compile(AlarmRuleType.HIGH, Map.of("high", 30, "durationS", 5), 0);
        when(ruleCache.rulesForPoint(PROJECT_ID, POINT_ID)).thenReturn(List.of(holder.rule));

        engine.onChange(PROJECT_ID, new PointChangeEvent(POINT_ID, 31d, 1_000L, 0));
        engine.onChange(PROJECT_ID, new PointChangeEvent(POINT_ID, 31d, 4_000L, 0));
        verify(eventService, never()).raise(any());

        // 条件中断，计时清零
        engine.onChange(PROJECT_ID, new PointChangeEvent(POINT_ID, 20d, 5_000L, 0));
        engine.onChange(PROJECT_ID, new PointChangeEvent(POINT_ID, 31d, 6_000L, 0));
        engine.onChange(PROJECT_ID, new PointChangeEvent(POINT_ID, 31d, 10_000L, 0));
        verify(eventService, never()).raise(any());

        engine.onChange(PROJECT_ID, new PointChangeEvent(POINT_ID, 31d, 11_100L, 0));
        verify(eventService, times(1)).raise(any());
    }

    @Test
    void gatewayOffline_shouldSuppressPointAlarm() {
        CompiledRuleHolder holder = compile(AlarmRuleType.HIGH, Map.of("high", 30), 0);
        when(ruleCache.rulesForPoint(PROJECT_ID, POINT_ID)).thenReturn(List.of(holder.rule));
        when(eventService.findActiveGatewayAlarm(PROJECT_ID, GATEWAY_ID))
                .thenReturn(Optional.of(gatewayEvent()));

        engine.onChange(PROJECT_ID, new PointChangeEvent(POINT_ID, 99d, 1_000L, 0));

        verify(eventService, never()).raise(any());
    }

    @Test
    void scanGateways_shouldRaiseSingleAlarmAndSuppressChildren() {
        when(ruleCache.projects()).thenReturn(Set.of(PROJECT_ID));
        when(gatewayRefLookup.listEnabled(PROJECT_ID))
                .thenReturn(List.of(new GatewayRef(GATEWAY_ID, PROJECT_ID, "GW-1", "一号网关", true)));
        when(gatewayStatusSource.online(GATEWAY_ID)).thenReturn(Optional.of(false));
        when(eventService.findActiveGatewayAlarm(PROJECT_ID, GATEWAY_ID))
                .thenReturn(Optional.empty(), Optional.of(gatewayEvent()));

        engine.scanGateways();
        engine.scanGateways();

        verify(eventService, times(1)).raise(any());
        verify(eventService, times(2)).suppressUnderGateway(PROJECT_ID, GATEWAY_ID, 900L);
    }

    @Test
    void scanGateways_shouldClearWhenBackOnline() {
        when(ruleCache.projects()).thenReturn(Set.of(PROJECT_ID));
        when(gatewayRefLookup.listEnabled(PROJECT_ID))
                .thenReturn(List.of(new GatewayRef(GATEWAY_ID, PROJECT_ID, "GW-1", "一号网关", true)));
        when(gatewayStatusSource.online(GATEWAY_ID)).thenReturn(Optional.of(true));
        when(eventService.findActiveGatewayAlarm(PROJECT_ID, GATEWAY_ID))
                .thenReturn(Optional.of(gatewayEvent()));

        engine.scanGateways();

        verify(eventService).clear(900L);
        verify(eventService, never()).raise(any());
    }

    @Test
    void scanComm_shouldAlarmOnStaleAndClearWhenFresh() {
        CompiledRuleHolder holder = compile(AlarmRuleType.COMM, Map.of("commTimeoutS", 90), 0);
        when(ruleCache.projects()).thenReturn(Set.of(PROJECT_ID));
        when(ruleCache.rules(PROJECT_ID)).thenReturn(List.of(holder.rule));

        // 没有快照：判定通讯中断
        when(currentValueLookup.read(any())).thenReturn(Map.of());
        engine.scanComm();
        verify(eventService, times(1)).raise(any());

        // 恢复：质量正常且时间新鲜
        when(currentValueLookup.read(any())).thenReturn(Map.of(POINT_ID,
                new CurrentValue(POINT_ID, 22d, 0, System.currentTimeMillis())));
        engine.scanComm();
        verify(eventService, times(1)).clear(555L);
    }

    @Test
    void shelved_shouldNotRaise() {
        CompiledRuleHolder holder = compile(AlarmRuleType.HIGH, Map.of("high", 30), 0);
        when(ruleCache.rulesForPoint(PROJECT_ID, POINT_ID)).thenReturn(List.of(holder.rule));
        when(shelfService.isShelved(eq(PROJECT_ID), eq(POINT_ID), any(), any())).thenReturn(true);

        engine.onChange(PROJECT_ID, new PointChangeEvent(POINT_ID, 99d, 1_000L, 0));

        verify(eventService, never()).raise(any());
    }

    private CompiledRuleHolder compile(AlarmRuleType type, Map<String, Object> params, int level) {
        var entity = new com.bms.platform.alarm.infra.entity.AlarmRuleEntity();
        entity.setId(RULE_ID);
        entity.setProjectId(PROJECT_ID);
        entity.setName("规则-" + type);
        entity.setRuleType(type);
        entity.setLevel(level);
        entity.setParams(params);
        RuleParams parsed = RuleParams.parse(type, params);
        Map<Long, AlarmPointRef> points = new LinkedHashMap<>();
        points.put(POINT_ID, point);
        return new CompiledRuleHolder(new AlarmRuleCache.CompiledRule(entity, parsed, points));
    }

    private static AlarmEventEntity gatewayEvent() {
        AlarmEventEntity entity = new AlarmEventEntity();
        entity.setId(900L);
        entity.setProjectId(PROJECT_ID);
        entity.setRuleId(0L);
        entity.setPointId(0L);
        entity.setGatewayId(GATEWAY_ID);
        entity.setLevel(2);
        entity.setStatus(AlarmStatus.ACTIVE_UNACK);
        entity.setTriggeredAt(OffsetDateTime.now());
        return entity;
    }

    private static AlarmEventView view(long id) {
        return new AlarmEventView(id, PROJECT_ID, RULE_ID, POINT_ID, 700L, 10L, GATEWAY_ID, 1,
                AlarmStatus.ACTIVE_UNACK, 31d, OffsetDateTime.now(), null, null, null, null, null, 1,
                "RULE", null, null, "规则", "送风温度");
    }

    private record CompiledRuleHolder(AlarmRuleCache.CompiledRule rule) {
    }
}
