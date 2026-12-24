package com.bms.gateway.core;

import com.bms.gateway.model.PointSample;
import java.util.ArrayList;
import java.util.List;

/**
 * 数据打包（mqtt-protocol 4）：按 1 秒或攒满 1000 点触发；一条消息只携带一个 cfgVer。
 */
public final class DataBatcher {

    private final int maxPoints;

    private final long flushIntervalMs;

    private final List<PointSample> samples = new ArrayList<>();

    private long configVersion = -1;

    private long firstAddedAt = -1;

    public DataBatcher(int maxPoints, long flushIntervalMs) {
        this.maxPoints = Math.max(1, maxPoints);
        this.flushIntervalMs = Math.max(1, flushIntervalMs);
    }

    public synchronized void add(PointSample sample, long version, long now) {
        if (!samples.isEmpty() && version != configVersion) {
            throw new IllegalStateException("配置切换前必须 flush 数据批次");
        }
        if (samples.isEmpty()) {
            configVersion = version;
            firstAddedAt = now;
        }
        samples.add(sample);
    }

    public synchronized int size() {
        return samples.size();
    }

    /**
     * 取出可以发送的批次：攒满上限、到达攒批间隔或强制 flush 时返回，否则返回空列表。
     */
    public synchronized List<Batch> drain(long now, boolean force) {
        if (samples.isEmpty()) {
            return List.of();
        }
        boolean ready = force || samples.size() >= maxPoints || now - firstAddedAt >= flushIntervalMs;
        if (!ready) {
            return List.of();
        }
        List<Batch> batches = new ArrayList<>();
        long version = configVersion;
        for (int index = 0; index < samples.size(); index += maxPoints) {
            int end = Math.min(samples.size(), index + maxPoints);
            batches.add(new Batch(List.copyOf(samples.subList(index, end)), version));
        }
        samples.clear();
        configVersion = -1;
        firstAddedAt = -1;
        return batches;
    }

    public record Batch(List<PointSample> samples, long configVersion) {
    }
}
