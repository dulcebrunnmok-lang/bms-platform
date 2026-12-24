package com.bms.platform.asset.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Brick 映射匹配规则（domain-model 3.5、3.6）。
 */
class BrickRuleTest {

    @Test
    void resolve_shouldPreferRuleWithMoreRequiredMarkers() {
        List<BrickRule> rules = List.of(
                new BrickRule(new String[]{"temp", "sensor"}, null, "Temperature_Sensor", 100),
                new BrickRule(new String[]{"supply", "air", "temp", "sensor"}, null,
                        "Supply_Air_Temperature_Sensor", 100));

        assertThat(BrickRule.resolve(rules, List.of("supply", "air", "temp", "sensor"), null))
                .contains("Supply_Air_Temperature_Sensor");
    }

    @Test
    void resolve_whenSameMarkerCount_shouldUsePriority() {
        List<BrickRule> rules = List.of(
                new BrickRule(new String[]{"run", "sensor"}, null, "Run_Status", 10),
                new BrickRule(new String[]{"run", "sensor"}, "fan", "Fan_Status", 110));

        assertThat(BrickRule.resolve(rules, List.of("run", "sensor"), "fan")).contains("Fan_Status");
        assertThat(BrickRule.resolve(rules, List.of("run", "sensor"), "pump")).contains("Run_Status");
    }

    @Test
    void resolve_whenEquipTypeMismatch_shouldSkipRule() {
        List<BrickRule> rules = List.of(new BrickRule(new String[]{"run", "sensor"}, "fan", "Fan_Status", 100));

        assertThat(BrickRule.resolve(rules, List.of("run", "sensor"), "pump")).isEmpty();
        assertThat(BrickRule.resolve(rules, List.of("run", "sensor"), null)).isEmpty();
    }

    @Test
    void resolve_whenMarkersMissing_shouldReturnEmpty() {
        List<BrickRule> rules = List.of(
                new BrickRule(new String[]{"supply", "air", "temp", "sensor"}, null,
                        "Supply_Air_Temperature_Sensor", 100));

        assertThat(BrickRule.resolve(rules, List.of("supply", "air"), null)).isEmpty();
        assertThat(BrickRule.resolve(List.of(), List.of("supply"), null)).isEmpty();
    }
}
