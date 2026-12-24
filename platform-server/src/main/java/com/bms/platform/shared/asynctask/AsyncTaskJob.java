package com.bms.platform.shared.asynctask;

import java.util.Map;

/**
 * 异步任务体：在后台线程执行，返回值写入 {@code async_task.result}（JSONB）。
 *
 * <p>执行线程由 {@link AsyncTaskService} 设置好租户上下文，任务体可以直接查询业务表；
 * 但没有登录用户的安全上下文，因此权限校验必须在提交任务前完成。
 */
@FunctionalInterface
public interface AsyncTaskJob {

    /**
     * 执行任务。
     *
     * @param progress 进度回调（0~1），用于长时间任务反馈
     * @return 任务结果，写入 {@code async_task.result}
     * @throws Exception 任何异常都会让任务标记为 FAILED，并记录异常信息
     */
    Map<String, Object> run(ProgressReporter progress) throws Exception;

    /** 进度上报。 */
    @FunctionalInterface
    interface ProgressReporter {

        void report(double progress);
    }
}
