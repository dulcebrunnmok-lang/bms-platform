package com.bms.platform.control.web.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 预校验请求（contracts/openapi/control.yaml 的 CommandIntent）。
 */
public record CommandIntentRequest(
        @NotBlank String pointId,
        Object value,
        String action,
        String source) {
}
