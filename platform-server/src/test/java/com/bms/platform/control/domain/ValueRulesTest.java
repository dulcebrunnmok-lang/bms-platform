package com.bms.platform.control.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * 目标值校验（control-safety.md 第 4 节第 6 步）。
 */
class ValueRulesTest {

    private static WritePolicy policy() {
        return WritePolicy.parse(Map.of(
                "level", "L2",
                "min", 16,
                "max", 30,
                "step", 0.5));
    }

    @Test
    void check_whenAnalogValueInRange_shouldPass() {
        assertThat(ValueRules.check(policy(), "ANALOG", 22.5D)).isEmpty();
    }

    @Test
    void check_whenAnalogValueBelowMin_shouldFail() {
        assertThat(ValueRules.check(policy(), "ANALOG", 15.5D))
                .hasValueSatisfying(reason -> assertThat(reason).contains("低于允许下限"));
    }

    @Test
    void check_whenAnalogValueAboveMax_shouldFail() {
        assertThat(ValueRules.check(policy(), "ANALOG", 31D))
                .hasValueSatisfying(reason -> assertThat(reason).contains("高于允许上限"));
    }

    @Test
    void check_whenValueNotMultipleOfStep_shouldFail() {
        assertThat(ValueRules.check(policy(), "ANALOG", 22.3D))
                .hasValueSatisfying(reason -> assertThat(reason).contains("步长"));
    }

    @Test
    void check_whenAnalogValueIsNotNumeric_shouldFail() {
        assertThat(ValueRules.check(policy(), "ANALOG", "abc"))
                .hasValueSatisfying(reason -> assertThat(reason).contains("必须是数值"));
    }

    @Test
    void check_whenDigitalValueIsBoolean_shouldPass() {
        WritePolicy digital = WritePolicy.parse(Map.of("level", "L1", "allowedValues", List.of(0, 1)));
        assertThat(ValueRules.check(digital, "DIGITAL", true)).isEmpty();
        assertThat(ValueRules.check(digital, "DIGITAL", 1)).isEmpty();
    }

    @Test
    void check_whenValueNotInAllowedValues_shouldFail() {
        WritePolicy digital = WritePolicy.parse(Map.of("level", "L1", "allowedValues", List.of(0, 1)));
        assertThat(ValueRules.check(digital, "DIGITAL", 2))
                .hasValueSatisfying(reason -> assertThat(reason).contains("允许值"));
    }

    @Test
    void check_whenValueIsNull_shouldFail() {
        assertThat(ValueRules.check(policy(), "ANALOG", null))
                .hasValueSatisfying(reason -> assertThat(reason).contains("不能为空"));
    }
}
