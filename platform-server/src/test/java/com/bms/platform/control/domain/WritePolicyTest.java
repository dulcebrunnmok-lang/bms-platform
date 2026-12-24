package com.bms.platform.control.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * 写策略解析（control-safety.md 第 2、3 节）。
 */
class WritePolicyTest {

    @Test
    void parse_whenPolicyMissing_shouldDefaultToL3AndOnlyAllowUi() {
        WritePolicy policy = WritePolicy.parse(null);

        assertThat(policy.level()).isEqualTo(ControlLevel.L3);
        assertThat(policy.requiresConfirm()).isTrue();
        assertThat(policy.requiresReason()).isTrue();
        assertThat(policy.allowsSource(CommandSource.UI)).isTrue();
        assertThat(policy.allowsSource(CommandSource.SCHEDULE)).isFalse();
        assertThat(policy.allowsSource(CommandSource.API)).isFalse();
        assertThat(policy.allowsSource(CommandSource.AI)).isFalse();
    }

    @Test
    void parse_whenLevelL1WithoutAllowedSources_shouldAllowDefaultSourcesExceptAi() {
        WritePolicy policy = WritePolicy.parse(Map.of("level", "L1"));

        assertThat(policy.allowsSource(CommandSource.UI)).isTrue();
        assertThat(policy.allowsSource(CommandSource.SCHEDULE)).isTrue();
        assertThat(policy.allowsSource(CommandSource.API)).isTrue();
        assertThat(policy.allowsSource(CommandSource.AI)).isFalse();
    }

    @Test
    void parse_whenLevelL1_shouldNotRequireConfirmOrReason() {
        WritePolicy policy = WritePolicy.parse(Map.of("level", "L1"));

        assertThat(policy.level()).isEqualTo(ControlLevel.L1);
        assertThat(policy.requiresConfirm()).isFalse();
        assertThat(policy.requiresReason()).isFalse();
    }

    @Test
    void parse_whenAllowedSourcesGiven_shouldOnlyAllowThoseSources() {
        WritePolicy policy = WritePolicy.parse(Map.of(
                "level", "L2",
                "allowedSources", List.of("UI", "RULE")));

        assertThat(policy.allowsSource(CommandSource.UI)).isTrue();
        assertThat(policy.allowsSource(CommandSource.RULE)).isTrue();
        assertThat(policy.allowsSource(CommandSource.API)).isFalse();
        assertThat(policy.allowsSource(CommandSource.SCHEDULE)).isFalse();
    }

    @Test
    void parse_whenL3_shouldRejectNonUiEvenIfListed() {
        WritePolicy policy = WritePolicy.parse(Map.of(
                "level", "L3",
                "allowedSources", List.of("UI", "SCHEDULE")));

        assertThat(policy.allowsSource(CommandSource.UI)).isTrue();
        assertThat(policy.allowsSource(CommandSource.SCHEDULE)).isFalse();
    }

    @Test
    void parse_shouldReadRangeStepPriorityAndReadback() {
        WritePolicy policy = WritePolicy.parse(Map.of(
                "level", "L2",
                "min", 16,
                "max", 30,
                "step", 0.5,
                "bacnetPriority", 10,
                "minIntervalS", 15,
                "readback", Map.of("delayMs", 1000, "tolerance", 0.2, "timeoutMs", 5000),
                "interlocks", List.of(Map.of("expr", "${100050} == 1", "message", "水泵未运行"))));

        assertThat(policy.min()).isEqualTo(16D);
        assertThat(policy.max()).isEqualTo(30D);
        assertThat(policy.step()).isEqualTo(0.5D);
        assertThat(policy.bacnetPriority()).isEqualTo(10);
        assertThat(policy.minIntervalS()).isEqualTo(15);
        assertThat(policy.readback()).isEqualTo(new ReadbackSpec(1000L, 0.2D, 5000L));
        assertThat(policy.interlockReferences()).containsExactly(100050L);
        assertThat(policy.interlocks().get(0).message()).isEqualTo("水泵未运行");
    }

    @Test
    void parse_whenReadbackMissing_shouldUseDefaults() {
        WritePolicy policy = WritePolicy.parse(Map.of("level", "L2"));

        assertThat(policy.readback()).isEqualTo(ReadbackSpec.DEFAULT);
    }
}
