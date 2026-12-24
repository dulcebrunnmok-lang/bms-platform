package com.bms.platform.control.domain;

/**
 * 校验流水线单步结果（control-safety.md 第 4 节、contracts/openapi/control.yaml 的 PrepareResult.checks）。
 *
 * @param step    步骤编号 1~11
 * @param name    步骤名称
 * @param passed  是否通过
 * @param code    失败错误码（{@code CTL-xxx}）；通过时为空
 * @param message 说明；通过时为空
 */
public record ValidationCheck(int step, String name, boolean passed, String code, String message) {

    public static ValidationCheck pass(int step, String name) {
        return new ValidationCheck(step, name, true, null, null);
    }

    public static ValidationCheck fail(int step, String name, String code, String message) {
        return new ValidationCheck(step, name, false, code, message);
    }
}
