package com.bms.ingest.app;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;

/**
 * 接入链路指标（dev-conventions.md 3.5）：高频链路不打印逐条日志，只累加指标。
 *
 * <p>必须提供的指标：{@code ingest_points_total}、{@code ingest_batch_latency_seconds}、
 * {@code ingest_dropped_total{reason}}。
 */
public class IngestMetrics {

    private final MeterRegistry registry;
    private final Counter pointsTotal;
    private final Counter backfillTotal;
    private final Counter staleMarkedTotal;
    private final Counter clockSkewTotal;
    private final Counter gatewayOfflineTotal;

    public IngestMetrics(MeterRegistry registry) {
        this.registry = registry;
        this.pointsTotal = Counter.builder("ingest_points_total")
                .description("写入时序库的点位读数数量").register(registry);
        this.backfillTotal = Counter.builder("ingest_backfill_points_total")
                .description("补传数据点数").register(registry);
        this.staleMarkedTotal = Counter.builder("ingest_stale_marked_total")
                .description("被标记为 STALE 的点位数").register(registry);
        this.clockSkewTotal = Counter.builder("ingest_clock_skew_total")
                .description("网关时钟偏差超过 5 分钟的点位数").register(registry);
        this.gatewayOfflineTotal = Counter.builder("ingest_gateway_offline_total")
                .description("心跳超时判定为离线的网关数量").register(registry);
    }

    public void accepted(int count) {
        if (count > 0) {
            pointsTotal.increment(count);
        }
    }

    public void backfilled(int count) {
        if (count > 0) {
            backfillTotal.increment(count);
        }
    }

    public void dropped(String reason, int count) {
        if (count > 0) {
            registry.counter("ingest_dropped_total", "reason", reason).increment(count);
        }
    }

    public void staleMarked(int count) {
        if (count > 0) {
            staleMarkedTotal.increment(count);
        }
    }

    public void clockSkew(int count) {
        if (count > 0) {
            clockSkewTotal.increment(count);
        }
    }

    public void gatewayOffline(int count) {
        if (count > 0) {
            gatewayOfflineTotal.increment(count);
        }
    }

    /** 单条消息处理耗时（含校验、写时序库、写快照、发事件）。 */
    public void recordLatency(String kind, Duration duration) {
        Timer.builder("ingest_batch_latency_seconds")
                .description("单条上行消息从消费到落库的耗时")
                .tag("kind", kind)
                .register(registry)
                .record(duration);
    }
}
