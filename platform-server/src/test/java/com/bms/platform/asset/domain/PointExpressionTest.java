package com.bms.platform.asset.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bms.platform.asset.api.AssetErrorCode;
import com.bms.platform.shared.error.BizException;
import org.junit.jupiter.api.Test;

/**
 * 计算点表达式语法与引用（domain-model 7.1、不变量 2）。
 */
class PointExpressionTest {

    @Test
    void references_shouldExtractPointIdsInOrder() {
        assertThat(PointExpression.references("(${1001} + ${1002}) / 2")).containsExactly(1001L, 1002L);
        assertThat(PointExpression.references("${7}*${7}")).containsExactly(7L);
        assertThat(PointExpression.references("1")).isEmpty();
    }

    @Test
    void validateSyntax_whenExpressionLegal_shouldPass() {
        assertThatCode(() -> PointExpression.validateSyntax("(${1}+${2})/2")).doesNotThrowAnyException();
        assertThatCode(() -> PointExpression.validateSyntax("max(${1},${2}) - min(${3},4)")).doesNotThrowAnyException();
        assertThatCode(() -> PointExpression.validateSyntax("1")).doesNotThrowAnyException();
    }

    @Test
    void validateSyntax_whenFunctionUnknown_shouldReject() {
        assertThatThrownBy(() -> PointExpression.validateSyntax("foo(${1})"))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(AssetErrorCode.EXPRESSION_INVALID));
    }

    @Test
    void validateSyntax_whenParenthesesUnbalanced_shouldReject() {
        assertThatThrownBy(() -> PointExpression.validateSyntax("(${1}+2"))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(AssetErrorCode.EXPRESSION_INVALID));
    }

    @Test
    void validateSyntax_whenExpressionIncomplete_shouldReject() {
        assertThatThrownBy(() -> PointExpression.validateSyntax("1+"))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(AssetErrorCode.EXPRESSION_INVALID));
    }

    @Test
    void validateSyntax_whenBlank_shouldRequireExpression() {
        assertThatThrownBy(() -> PointExpression.validateSyntax(" "))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(AssetErrorCode.POINT_EXPRESSION_REQUIRED));
    }
}
