package com.bms.platform.realtime.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 实时订阅请求（api-design.md 5.2）：SEND /app/rt.subscribe。
 */
public record RtSubscribeRequest(
        @NotBlank String viewId,
        @NotEmpty @Size(max = 2000) List<String> pointIds) {
}
