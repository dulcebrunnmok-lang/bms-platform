package com.bms.ingest.support;

import com.bms.platform.timeseries.api.AccumBucket;
import com.bms.platform.timeseries.api.AnalogBucket;
import com.bms.platform.timeseries.api.DigitalBucket;
import com.bms.platform.timeseries.api.PointSample;
import com.bms.platform.timeseries.api.PointValueType;
import com.bms.platform.timeseries.api.RecomputeQueue;
import com.bms.platform.timeseries.api.RecomputeTask;
import com.bms.platform.timeseries.api.Resolution;
import com.bms.platform.timeseries.api.TimeSeriesRepository;
import com.bms.platform.timeseries.api.TsValue;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** 测试用时序仓库：记录写入内容，可选地把 BACKFILL 写入重算队列（与 T05 实现行为一致）。 */
public class RecordingTimeSeriesRepository implements TimeSeriesRepository {

    private final List<PointSample> written = new ArrayList<>();

    private final List<RecomputeTask> recomputeTasks = new ArrayList<>();

    public List<PointSample> written() {
        return written;
    }

    public List<RecomputeTask> recomputeTasks() {
        return recomputeTasks;
    }

    @Override
    public void write(List<PointSample> samples) {
        written.addAll(samples);
        for (PointSample sample : samples) {
            if (sample.isBackfill()) {
                recomputeTasks.add(new RecomputeTask(sample.projectId(), sample.pointId(), sample.type(),
                        sample.tsMillis(), sample.tsMillis()));
            }
        }
    }

    @Override
    public List<TsValue> queryRaw(long pointId, PointValueType type, long fromMillis, long toMillis) {
        return List.of();
    }

    @Override
    public List<AnalogBucket> queryAnalog(long pointId, Resolution resolution, long fromMillis, long toMillis) {
        return List.of();
    }

    @Override
    public List<DigitalBucket> queryDigital(long pointId, Resolution resolution, long fromMillis, long toMillis) {
        return List.of();
    }

    @Override
    public List<AccumBucket> queryAccum(long pointId, Resolution resolution, long fromMillis, long toMillis) {
        return List.of();
    }

    @Override
    public Optional<TsValue> latest(long pointId, PointValueType type) {
        return Optional.empty();
    }

    @Override
    public void writeAnalogDaily(long projectId, long pointId, List<AnalogBucket> dailyBuckets) {
        // 接入链路不写日聚合
    }

    /** 供需要重算队列的场景直接注入。 */
    public RecomputeQueue recomputeQueue() {
        return new RecomputeQueue() {
            @Override
            public void enqueue(RecomputeTask task) {
                recomputeTasks.add(task);
            }

            @Override
            public List<RecomputeTask> poll(int max) {
                return List.of();
            }

            @Override
            public int size() {
                return recomputeTasks.size();
            }
        };
    }
}
