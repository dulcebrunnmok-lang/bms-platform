package com.bms.platform.timeseries.api;

/**
 * 重算任务（domain-model.md 10.4）：补传数据晚于流计算窗口到达时，需要重算的时间段。
 *
 * @param projectId 项目 ID
 * @param pointId   点位 ID
 * @param type      值类型
 * @param fromMillis 受影响时间段起点（Unix 毫秒）
 * @param toMillis   受影响时间段终点（Unix 毫秒）
 */
public record RecomputeTask(long projectId, long pointId, PointValueType type, long fromMillis, long toMillis) {
}
