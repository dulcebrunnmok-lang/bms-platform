package com.bms.platform.asset.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * 计算点环检测（不变量 2）。
 */
class ExpressionCycleDetectorTest {

    @Test
    void hasCycle_whenChainEnds_shouldReturnFalse() {
        Map<Long, String> expressions = Map.of(
                1L, "${2} + 1",
                2L, "${3} * 2",
                3L, "1");

        assertThat(ExpressionCycleDetector.hasCycle(1L, expressions::get)).isFalse();
    }

    @Test
    void hasCycle_whenSelfReference_shouldReturnTrue() {
        assertThat(ExpressionCycleDetector.hasCycle(1L, id -> "${1}")).isTrue();
    }

    @Test
    void hasCycle_whenMutualReference_shouldReturnTrue() {
        Map<Long, String> expressions = Map.of(
                1L, "${2}",
                2L, "${1}");

        assertThat(ExpressionCycleDetector.hasCycle(1L, expressions::get)).isTrue();
    }

    @Test
    void hasCycle_whenReachableLoopExists_shouldReturnTrue() {
        Map<Long, String> expressions = Map.of(
                1L, "${2}",
                2L, "${3}",
                3L, "${2}");

        assertThat(ExpressionCycleDetector.hasCycle(1L, expressions::get)).isTrue();
    }

    @Test
    void hasCycle_whenReferenceIsNotVirtual_shouldReturnFalse() {
        assertThat(ExpressionCycleDetector.hasCycle(1L, id -> id == 1L ? "${2}" : null)).isFalse();
    }
}
