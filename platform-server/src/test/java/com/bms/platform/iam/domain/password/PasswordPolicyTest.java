package com.bms.platform.iam.domain.password;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * 密码策略（api-design.md 第 2 节：至少 10 位且包含 3 类字符）。
 */
class PasswordPolicyTest {

    @Test
    void violationOf_whenShorterThanTen_shouldReportLength() {
        assertThat(PasswordPolicy.violationOf("Ab1!xyz"))
                .hasValueSatisfying(violation -> assertThat(violation).contains("至少 10 位"));
    }

    @Test
    void violationOf_whenOnlyTwoCharacterClasses_shouldReject() {
        assertThat(PasswordPolicy.violationOf("abcdefghij1234"))
                .hasValueSatisfying(violation -> assertThat(violation).contains("3 类"));
    }

    @Test
    void violationOf_whenThreeClassesAndTenChars_shouldAccept() {
        assertThat(PasswordPolicy.violationOf("Abcdefgh12")).isEmpty();
    }

    @Test
    void violationOf_whenNull_shouldReject() {
        assertThat(PasswordPolicy.violationOf(null)).isPresent();
    }
}
