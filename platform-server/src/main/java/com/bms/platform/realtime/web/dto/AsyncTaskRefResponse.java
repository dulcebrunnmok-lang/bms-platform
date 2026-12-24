package com.bms.platform.realtime.web.dto;

/**
 * 异步任务引用（contracts/openapi/common.yaml 的 AsyncTaskRef）。
 */
public record AsyncTaskRefResponse(String taskId) {
}
