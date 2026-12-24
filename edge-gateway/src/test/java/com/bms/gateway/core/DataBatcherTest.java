package com.bms.gateway.core;

import static org.assertj.core.api.Assertions.assertThat;

import com.bms.gateway.model.PointSample;
import com.bms.gateway.model.Quality;
import java.util.List;
import org.junit.jupiter.api.Test;

class DataBatcherTest {

    @Test
    void flushesWhenMaxPointsReached() {
        DataBatcher batcher = new DataBatcher(2, 1000);
        batcher.add(new PointSample(1, 0, 1.0, Quality.GOOD), 1, 0);
        assertThat(batcher.drain(0, false)).isEmpty();
        batcher.add(new PointSample(2, 0, 2.0, Quality.GOOD), 1, 0);
        List<DataBatcher.Batch> batches = batcher.drain(0, false);
        assertThat(batches).hasSize(1);
        assertThat(batches.get(0).samples()).hasSize(2);
        assertThat(batches.get(0).configVersion()).isEqualTo(1);
    }

    @Test
    void flushesAfterInterval() {
        DataBatcher batcher = new DataBatcher(1000, 1000);
        batcher.add(new PointSample(1, 0, 1.0, Quality.GOOD), 3, 0);
        assertThat(batcher.drain(999, false)).isEmpty();
        assertThat(batcher.drain(1000, false)).hasSize(1);
    }

    @Test
    void forceFlushesPartialBatch() {
        DataBatcher batcher = new DataBatcher(1000, 60_000);
        batcher.add(new PointSample(1, 0, 1.0, Quality.GOOD), 5, 0);
        assertThat(batcher.drain(10, true)).hasSize(1);
        assertThat(batcher.size()).isZero();
    }

    @Test
    void chunksLargeBatch() {
        DataBatcher batcher = new DataBatcher(2, 0);
        for (int index = 0; index < 5; index++) {
            batcher.add(new PointSample(index, 0, index, Quality.GOOD), 1, 0);
        }
        List<DataBatcher.Batch> batches = batcher.drain(0, true);
        assertThat(batches).hasSize(3);
        assertThat(batches.get(0).samples()).hasSize(2);
        assertThat(batches.get(2).samples()).hasSize(1);
    }
}
