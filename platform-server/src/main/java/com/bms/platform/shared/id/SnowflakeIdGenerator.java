package com.bms.platform.shared.id;

import java.util.function.LongSupplier;

/**
 * 雪花 ID 生成器（64 位：1 位符号 + 41 位时间 + 5 位数据中心 + 5 位机器 + 12 位序列）。
 *
 * <p>线程安全；同一毫秒内单节点最多 4096 个 ID。发生时钟回拨时：
 * 回拨不超过 5ms 则等待追平，超过则抛异常，避免生成重复 ID。
 */
public final class SnowflakeIdGenerator {

    /** 默认纪元：2024-01-01T00:00:00Z。 */
    public static final long DEFAULT_EPOCH_MILLIS = 1704067200000L;

    private static final long WORKER_ID_BITS = 5L;
    private static final long DATACENTER_ID_BITS = 5L;
    private static final long SEQUENCE_BITS = 12L;

    private static final long MAX_WORKER_ID = ~(-1L << WORKER_ID_BITS);
    private static final long MAX_DATACENTER_ID = ~(-1L << DATACENTER_ID_BITS);
    private static final long SEQUENCE_MASK = ~(-1L << SEQUENCE_BITS);

    private static final long WORKER_ID_SHIFT = SEQUENCE_BITS;
    private static final long DATACENTER_ID_SHIFT = SEQUENCE_BITS + WORKER_ID_BITS;
    private static final long TIMESTAMP_SHIFT = SEQUENCE_BITS + WORKER_ID_BITS + DATACENTER_ID_BITS;

    /** 允许自动等待的最大时钟回拨（毫秒）。 */
    private static final long MAX_BACKWARD_WAIT_MILLIS = 5L;

    private final long workerId;
    private final long datacenterId;
    private final long epochMillis;
    private final LongSupplier clock;

    private long sequence = 0L;
    private long lastTimestamp = -1L;

    public SnowflakeIdGenerator(long workerId, long datacenterId) {
        this(workerId, datacenterId, DEFAULT_EPOCH_MILLIS, System::currentTimeMillis);
    }

    SnowflakeIdGenerator(long workerId, long datacenterId, long epochMillis, LongSupplier clock) {
        if (workerId < 0 || workerId > MAX_WORKER_ID) {
            throw new IllegalArgumentException("workerId 必须在 0~" + MAX_WORKER_ID + " 之间");
        }
        if (datacenterId < 0 || datacenterId > MAX_DATACENTER_ID) {
            throw new IllegalArgumentException("datacenterId 必须在 0~" + MAX_DATACENTER_ID + " 之间");
        }
        this.workerId = workerId;
        this.datacenterId = datacenterId;
        this.epochMillis = epochMillis;
        this.clock = clock;
    }

    /** 生成下一个 ID。 */
    public synchronized long nextId() {
        long timestamp = clock.getAsLong();
        if (timestamp < lastTimestamp) {
            long offset = lastTimestamp - timestamp;
            if (offset > MAX_BACKWARD_WAIT_MILLIS) {
                throw new IllegalStateException("检测到时钟回拨 " + offset + "ms，拒绝生成 ID");
            }
            timestamp = waitUntil(lastTimestamp);
        }
        if (timestamp == lastTimestamp) {
            sequence = (sequence + 1) & SEQUENCE_MASK;
            if (sequence == 0) {
                timestamp = waitUntil(lastTimestamp + 1);
            }
        } else {
            sequence = 0L;
        }
        lastTimestamp = timestamp;
        return ((timestamp - epochMillis) << TIMESTAMP_SHIFT)
                | (datacenterId << DATACENTER_ID_SHIFT)
                | (workerId << WORKER_ID_SHIFT)
                | sequence;
    }

    private long waitUntil(long target) {
        long timestamp = clock.getAsLong();
        while (timestamp < target) {
            Thread.onSpinWait();
            timestamp = clock.getAsLong();
        }
        return timestamp;
    }
}
