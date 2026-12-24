package com.bms.platform.asset.web.dto;

/**
 * 异步任务引用（contracts/openapi/common.yaml 的 AsyncTaskRef）。
 */
public record AsyncTaskRefResponse(String taskId) {
}
