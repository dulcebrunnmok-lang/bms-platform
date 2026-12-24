package com.bms.platform.energy.domain;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * T40 验收：领域不变量 4、6、7（以及拓扑无环）。
 */
class MeterRulesTest {

    private static final OffsetDateTime T0 = OffsetDateTime.parse("2026-01-01T00:00:00Z");

    @Test
    void invariant4_shouldOnlyBindAccumPointAndOnlyOneMeter() {
        assertThatCode(() -> MeterRules.requireAccumPoint("ACCUM")).doesNotThrowAnyException();
        assertThatThrownBy(() -> MeterRules.requireAccumPoint("ANALOG"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ACCUM");
        assertThatCode(() -> MeterRules.requirePointNotBound(false)).doesNotThrowAnyException();
        assertThatThrownBy(() -> MeterRules.requirePointNotBound(true))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("只能绑定一个");
    }

    @Test
    void invariant6_shouldRejectOverlappingRatioRanges() {
        List<MeterRules.Range> existing = List.of(
                new MeterRules.Range(T0, T0.plusDays(30)));

        assertThatThrownBy(() -> MeterRules.requireNoRatioOverlap(existing, T0.plusDays(10),
                T0.plusDays(40)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("重叠");
        // 首尾相接不算重叠
        assertThatCode(() -> MeterRules.requireNoRatioOverlap(existing, T0.plusDays(30),
                T0.plusDays(60))).doesNotThrowAnyException();
        // 当前生效区间与历史区间重叠
        assertThatThrownBy(() -> MeterRules.requireNoRatioOverlap(existing, T0.plusDays(1), null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void invariant7_shouldRequireCoefficientSumAtMostOne() {
        assertThatCode(() -> MeterRules.requireAllocationSum(new BigDecimal("0.7"),
                new BigDecimal("0.3"))).doesNotThrowAnyException();
        assertThatThrownBy(() -> MeterRules.requireAllocationSum(new BigDecimal("0.8"),
                new BigDecimal("0.3")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("不能超过 1");
        assertThatThrownBy(() -> MeterRules.requireAllocationSum(BigDecimal.ZERO, BigDecimal.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void invariant5_shouldRejectMeterTopologyCycle() {
        // 1 → 2 → 3（parentById: 子 → 父）
        Map<Long, Long> parents = Map.of(2L, 1L, 3L, 2L);

        assertThatThrownBy(() -> MeterRules.requireNoCycle(1L, 3L, parents))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("环");
        assertThatCode(() -> MeterRules.requireNoCycle(4L, 3L, parents)).doesNotThrowAnyException();
    }
}
