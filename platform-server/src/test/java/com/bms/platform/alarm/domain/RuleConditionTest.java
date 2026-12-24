package com.bms.platform.alarm.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * T33 验收：五类规则的条件判定（死区、质量码、变化率）。
 */
class RuleConditionTest {

    @Test
    void high_shouldHarnessDeadband() {
        RuleParams params = RuleParams.parse(AlarmRuleType.HIGH,
                Map.of("high", 30, "deadband", 2));

        assertThat(RuleCondition.evaluate(AlarmRuleType.HIGH, params, 31d, 0, null, null, 1000))
                .isEqualTo(ConditionResult.ALARM);
        // 回落到 29：仍在死区内，不恢复
        assertThat(RuleCondition.evaluate(AlarmRuleType.HIGH, params, 29d, 0, null, null, 1000))
                .isEqualTo(ConditionResult.HOLD);
        assertThat(RuleCondition.evaluate(AlarmRuleType.HIGH, params, 27.9d, 0, null, null, 1000))
                .isEqualTo(ConditionResult.CLEAR);
    }

    @Test
    void low_shouldAlarmBelowThreshold() {
        RuleParams params = RuleParams.parse(AlarmRuleType.LOW, Map.of("low", 16, "deadband", 0.5));

        assertThat(RuleCondition.evaluate(AlarmRuleType.LOW, params, 15.9d, 0, null, null, 1000))
                .isEqualTo(ConditionResult.ALARM);
        assertThat(RuleCondition.evaluate(AlarmRuleType.LOW, params, 16.4d, 0, null, null, 1000))
                .isEqualTo(ConditionResult.HOLD);
        assertThat(RuleCondition.evaluate(AlarmRuleType.LOW, params, 16.6d, 0, null, null, 1000))
                .isEqualTo(ConditionResult.CLEAR);
    }

    @Test
    void state_shouldMatchNumberBooleanAndString() {
        assertThat(RuleCondition.evaluate(AlarmRuleType.STATE,
                RuleParams.parse(AlarmRuleType.STATE, Map.of("stateValue", 1)), 1d, 0, null, null, 1000))
                .isEqualTo(ConditionResult.ALARM);
        assertThat(RuleCondition.evaluate(AlarmRuleType.STATE,
                RuleParams.parse(AlarmRuleType.STATE, Map.of("stateValue", true)), 1d, 0, null, null, 1000))
                .isEqualTo(ConditionResult.ALARM);
        assertThat(RuleCondition.evaluate(AlarmRuleType.STATE,
                RuleParams.parse(AlarmRuleType.STATE, Map.of("stateValue", "FAULT")), 1d, 0, null, null,
                1000))
                .isEqualTo(ConditionResult.CLEAR);
    }

    @Test
    void roc_shouldUseWindowAndAbsoluteRate() {
        RuleParams params = RuleParams.parse(AlarmRuleType.ROC,
                Map.of("rocThreshold", 0.5, "rocWindowS", 10));

        // 10 秒内变化 10，速率 1/s >= 0.5/s
        assertThat(RuleCondition.evaluate(AlarmRuleType.ROC, params, 20d, 0, 10d, 0L, 10_000L))
                .isEqualTo(ConditionResult.ALARM);
        // 变化很小
        assertThat(RuleCondition.evaluate(AlarmRuleType.ROC, params, 10.1d, 0, 10d, 0L, 10_000L))
                .isEqualTo(ConditionResult.CLEAR);
        // 超过窗口，样本失效
        assertThat(RuleCondition.evaluate(AlarmRuleType.ROC, params, 20d, 0, 10d, 0L, 20_000L))
                .isEqualTo(ConditionResult.HOLD);
    }

    @Test
    void unusableQuality_shouldHoldThresholdRules() {
        RuleParams params = RuleParams.parse(AlarmRuleType.HIGH, Map.of("high", 30));

        assertThat(RuleCondition.evaluate(AlarmRuleType.HIGH, params, null, 0, null, null, 1000))
                .isEqualTo(ConditionResult.HOLD);
        assertThat(RuleCondition.evaluate(AlarmRuleType.HIGH, params, 99d, 0x0002, null, null, 1000))
                .isEqualTo(ConditionResult.HOLD);
        assertThat(RuleCondition.evaluate(AlarmRuleType.HIGH, params, 99d, 0x0008, null, null, 1000))
                .isEqualTo(ConditionResult.ALARM);
    }

    @Test
    void comm_shouldAlarmOnCommunicationBits() {
        RuleParams params = RuleParams.parse(AlarmRuleType.COMM, Map.of("commTimeoutS", 90));

        assertThat(RuleCondition.evaluate(AlarmRuleType.COMM, params, 1d, 0, null, null, 1000))
                .isEqualTo(ConditionResult.CLEAR);
        assertThat(RuleCondition.evaluate(AlarmRuleType.COMM, params, 1d, 0x0001, null, null, 1000))
                .isEqualTo(ConditionResult.ALARM);
        assertThat(RuleCondition.evaluate(AlarmRuleType.COMM, params, 1d, 0x0100, null, null, 1000))
                .isEqualTo(ConditionResult.ALARM);
    }

    @Test
    void params_shouldRejectMissingRequiredFields() {
        Map<String, Object> empty = new HashMap<>();
        assertThatThrownBy(() -> RuleParams.parse(AlarmRuleType.HIGH, empty))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("high");
        assertThatThrownBy(() -> RuleParams.parse(AlarmRuleType.ROC, Map.of("rocThreshold", 1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("rocWindowS");
        assertThatThrownBy(() -> RuleParams.parse(AlarmRuleType.STATE, Map.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("stateValue");
    }
}
