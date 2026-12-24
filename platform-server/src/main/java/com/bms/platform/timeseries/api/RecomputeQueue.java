package com.bms.platform.timeseries.api;

import java.util.List;

/**
 * 重算队列接口（domain-model.md 10.4）。
 *
 * <p>文档只规定了队列的行为，未规定持久化介质；一期由 M04 写入、定时任务消费。
 * 生产实现需要跨实例可见（建议 Redis Stream 或 PostgreSQL 表），存储方案在 T23 落地时确定。
 */
public interface RecomputeQueue {

    /** 入队。实现应保证同一“点位 + 时间段”重复入队不会产生错误结果（可合并或去重）。 */
    void enqueue(RecomputeTask task);

    /** 取出一批任务（取出即视为被消费）。 */
    List<RecomputeTask> poll(int max);

    /** 当前积压任务数（监控用）。 */
    int size();
}
