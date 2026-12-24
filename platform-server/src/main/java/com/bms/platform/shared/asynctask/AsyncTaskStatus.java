package com.bms.platform.shared.asynctask;

/**
 * 异步任务状态（api-design.md 第 4 节；对应 contracts/openapi/common.yaml 的 TaskStatus）。
 */
public enum AsyncTaskStatus {

    PENDING,
    RUNNING,
    SUCCESS,
    FAILED
}
