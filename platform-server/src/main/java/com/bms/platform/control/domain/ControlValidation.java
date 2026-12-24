package com.bms.platform.control.domain;

import java.util.List;
import java.util.Optional;

/**
 * 校验流水线结果（control-safety.md 第 4 节）：按顺序记录已执行的步骤，遇失败即停止。
 */
public record ControlValidation(ControlLevel level, List<ValidationCheck> checks) {

    public ControlValidation {
        checks = List.copyOf(checks);
    }

    public boolean allowed() {
        return checks.stream().allMatch(ValidationCheck::passed);
    }

    public boolean requiresConfirm() {
        return level.requiresConfirm();
    }

    public boolean requiresReason() {
        return level.requiresReason();
    }

    /** 第一个失败步骤。 */
    public Optional<ValidationCheck> failure() {
        return checks.stream().filter(check -> !check.passed()).findFirst();
    }

    /** 失败步骤的错误码；全部通过时为空。 */
    public Optional<String> failureCode() {
        return failure().map(ValidationCheck::code);
    }

    /** 失败说明；全部通过时为空。 */
    public Optional<String> failureMessage() {
        return failure().map(ValidationCheck::message);
    }
}
