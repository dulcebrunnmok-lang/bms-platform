package com.bms.platform.realtime.web.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 取消订阅请求（api-design.md 5.2）：SEND /app/rt.unsubscribe。
 */
public record RtUnsubscribeRequest(@NotBlank String viewId) {
}
