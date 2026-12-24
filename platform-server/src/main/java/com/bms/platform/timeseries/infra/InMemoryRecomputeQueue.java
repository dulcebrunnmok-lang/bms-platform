package com.bms.platform.timeseries.infra;

import com.bms.platform.timeseries.api.RecomputeQueue;
import com.bms.platform.timeseries.api.RecomputeTask;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 进程内重算队列，用于单实例与测试。
 *
 * <p>跨实例部署前必须换成共享存储实现（Redis Stream 或 PostgreSQL 表），
 * 否则重启或实例切换会丢失重算任务（见 {@link RecomputeQueue} 的说明）。
 */
public class InMemoryRecomputeQueue implements RecomputeQueue {

    private final Queue<RecomputeTask> tasks = new ConcurrentLinkedQueue<>();
    private final AtomicInteger size = new AtomicInteger();

    @Override
    public void enqueue(RecomputeTask task) {
        tasks.add(task);
        size.incrementAndGet();
    }

    @Override
    public List<RecomputeTask> poll(int max) {
        List<RecomputeTask> batch = new ArrayList<>(Math.max(0, Math.min(max, size.get())));
        for (int i = 0; i < max; i++) {
            RecomputeTask task = tasks.poll();
            if (task == null) {
                break;
            }
            size.decrementAndGet();
            batch.add(task);
        }
        return batch;
    }

    @Override
    public int size() {
        return size.get();
    }
}
