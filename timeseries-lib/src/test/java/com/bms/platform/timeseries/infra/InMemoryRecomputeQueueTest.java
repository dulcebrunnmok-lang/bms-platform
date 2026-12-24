package com.bms.platform.timeseries.infra;

import static org.assertj.core.api.Assertions.assertThat;

import com.bms.platform.timeseries.api.PointValueType;
import com.bms.platform.timeseries.api.RecomputeTask;
import org.junit.jupiter.api.Test;

class InMemoryRecomputeQueueTest {

    private final InMemoryRecomputeQueue queue = new InMemoryRecomputeQueue();

    @Test
    void enqueue_thenPoll_shouldReturnTasksInOrder() {
        queue.enqueue(new RecomputeTask(1L, 1001L, PointValueType.ANALOG, 10L, 20L));
        queue.enqueue(new RecomputeTask(1L, 1002L, PointValueType.DIGITAL, 30L, 40L));

        assertThat(queue.size()).isEqualTo(2);
        assertThat(queue.poll(10))
                .extracting(RecomputeTask::pointId)
                .containsExactly(1001L, 1002L);
        assertThat(queue.size()).isZero();
    }

    @Test
    void poll_whenMaxLessThanSize_shouldLeaveRemainingTasks() {
        queue.enqueue(new RecomputeTask(1L, 1L, PointValueType.ANALOG, 0L, 1L));
        queue.enqueue(new RecomputeTask(1L, 2L, PointValueType.ANALOG, 0L, 1L));

        assertThat(queue.poll(1)).hasSize(1);
        assertThat(queue.size()).isEqualTo(1);
    }

    @Test
    void poll_whenEmpty_shouldReturnEmptyBatch() {
        assertThat(queue.poll(5)).isEmpty();
    }
}
