package com.bms.platform.asset.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * 语义键顺序（domain-model 3.5 的示例逐个验证）。
 */
class TagSemanticsTest {

    private static final Map<String, TagGroup> GROUPS = Map.ofEntries(
            Map.entry("sensor", TagGroup.FUNCTION),
            Map.entry("sp", TagGroup.FUNCTION),
            Map.entry("temp", TagGroup.QUANTITY),
            Map.entry("energy", TagGroup.QUANTITY),
            Map.entry("run", TagGroup.QUANTITY),
            Map.entry("air", TagGroup.SUBSTANCE),
            Map.entry("water", TagGroup.SUBSTANCE),
            Map.entry("chilled", TagGroup.SUBSTANCE),
            Map.entry("elec", TagGroup.SUBSTANCE),
            Map.entry("supply", TagGroup.POSITION),
            Map.entry("return", TagGroup.POSITION),
            Map.entry("active", TagGroup.MODIFIER),
            Map.entry("total", TagGroup.MODIFIER));

    @Test
    void semanticKey_shouldFollowPositionSubstanceQuantityModifierFunction() {
        assertThat(TagSemantics.semanticKey(List.of("supply", "air", "temp", "sensor"), GROUPS))
                .isEqualTo("supply-air-temp-sensor");
        assertThat(TagSemantics.semanticKey(List.of("supply", "chilled", "water", "temp", "sensor"), GROUPS))
                .isEqualTo("supply-chilled-water-temp-sensor");
        assertThat(TagSemantics.semanticKey(List.of("return", "air", "temp", "sensor"), GROUPS))
                .isEqualTo("return-air-temp-sensor");
    }

    @Test
    void semanticKey_shouldOrderModifiersAlphabeticallyWithinGroup() {
        assertThat(TagSemantics.semanticKey(List.of("elec", "active", "energy", "total", "sensor"), GROUPS))
                .isEqualTo("elec-energy-active-total-sensor");
    }

    @Test
    void semanticKey_whenOnlyQuantityAndFunction_shouldKeepThatOrder() {
        assertThat(TagSemantics.semanticKey(List.of("run", "sensor"), GROUPS)).isEqualTo("run-sensor");
    }

    @Test
    void semanticKey_shouldPutUnknownTagsIntoCustomGroupAtEnd() {
        assertThat(TagSemantics.semanticKey(List.of("custom", "sensor"), GROUPS)).isEqualTo("sensor-custom");
    }

    @Test
    void semanticKey_whenNoMarkers_shouldReturnNull() {
        assertThat(TagSemantics.semanticKey(List.of(), GROUPS)).isNull();
        assertThat(TagSemantics.semanticKey(null, GROUPS)).isNull();
    }
}
