package com.bms.platform.control.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * 互锁表达式求值（control-safety.md 第 4 节第 8 步）。
 */
class InterlockExpressionTest {

    private static Map<Long, Double> values() {
        Map<Long, Double> values = new HashMap<>();
        values.put(100050L, 1D);
        values.put(100051L, 0D);
        values.put(100052L, 22.5D);
        return values;
    }

    @Test
    void satisfied_whenReferenceEqualsOne_shouldBeTrue() {
        assertThat(InterlockExpression.satisfied("${100050} == 1", values()::get)).isTrue();
    }

    @Test
    void satisfied_whenReferenceIsZero_shouldBeFalse() {
        assertThat(InterlockExpression.satisfied("${100050} == 1 && ${100051} == 1", values()::get)).isFalse();
    }

    @Test
    void satisfied_whenReferenceHasNoUsableValue_shouldBeFalse() {
        assertThat(InterlockExpression.satisfied("${999999} == 1", values()::get)).isFalse();
    }

    @Test
    void satisfied_whenLogicalOr_shouldBeTrue() {
        assertThat(InterlockExpression.satisfied("${100051} == 1 || ${100050} == 1", values()::get)).isTrue();
    }

    @Test
    void satisfied_whenArithmeticAndFunctions_shouldBeTrue() {
        assertThat(InterlockExpression.satisfied("min(${100052}, 30) > 20", values()::get)).isTrue();
        assertThat(InterlockExpression.satisfied("abs(${100051} - 1) == 1", values()::get)).isTrue();
        assertThat(InterlockExpression.satisfied("if(${100050} == 1, 1, 0) == 1", values()::get)).isTrue();
    }

    @Test
    void satisfied_whenSyntaxInvalid_shouldBeFalse() {
        assertThat(InterlockExpression.satisfied("${100050} ==", values()::get)).isFalse();
        assertThat(InterlockExpression.satisfied("${100050} >>> 1", values()::get)).isFalse();
    }

    @Test
    void references_shouldExtractPointIdsInOrderWithoutDuplicates() {
        assertThat(InterlockExpression.references("${100050} == 1 && (${100051} == 0 || ${100050} == 2)"))
                .containsExactly(100050L, 100051L);
    }
}
