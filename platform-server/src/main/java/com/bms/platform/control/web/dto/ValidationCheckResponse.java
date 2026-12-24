package com.bms.platform.control.web.dto;

/**
 * 校验流水线单步结果（contracts/openapi/control.yaml 的 PrepareResult.checks）。
 */
public record ValidationCheckResponse(int step, String name, boolean passed, String code, String message) {
}
