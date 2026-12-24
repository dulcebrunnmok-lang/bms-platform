package com.bms.platform.control.web.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 正式下发请求（contracts/openapi/control.yaml 的 CommandRequest）。
 */
public record CommandRequest(
        @NotBlank String pointId,
        Object value,
        String action,
        String source,
        String confirmToken,
        String reason) {
}
