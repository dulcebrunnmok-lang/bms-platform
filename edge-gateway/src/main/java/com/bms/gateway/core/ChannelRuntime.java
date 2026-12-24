package com.bms.gateway.core;

import com.bms.gateway.driver.DriverPlugin;
import com.bms.gateway.model.ChannelHealth;
import com.bms.gateway.model.GatewayConfig;
import com.bms.gateway.model.PointSample;
import com.bms.gateway.model.Quality;
import java.util.ArrayList;
import java.util.List;

/**
 * 通道运行时：持有一条通道的驱动实例与点位，负责单轮采集与健康统计。
 */
public final class ChannelRuntime implements AutoCloseable {

    private final GatewayConfig.ChannelConfig config;

    private final List<GatewayConfig.PointConfig> points;

    private final DriverPlugin driver;

    private volatile long nextPollAt;

    private volatile ChannelHealth health;

    public ChannelRuntime(GatewayConfig.ChannelConfig config, List<GatewayConfig.PointConfig> points,
            DriverPlugin driver) {
        this.config = config;
        this.points = List.copyOf(points);
        this.driver = driver;
        this.health = new ChannelHealth(ChannelHealth.OK, 0, 0, 0);
    }

    public GatewayConfig.ChannelConfig config() {
        return config;
    }

    public List<GatewayConfig.PointConfig> points() {
        return points;
    }

    public DriverPlugin driver() {
        return driver;
    }

    public long nextPollAt() {
        return nextPollAt;
    }

    public void scheduleNext(long at) {
        this.nextPollAt = at;
    }

    public ChannelHealth health() {
        return health;
    }

    /** 执行一轮采集；驱动异常时整通道点位标记为 COMM_FAIL（通讯失败必须立即上报质量码变化）。 */
    public synchronized List<PointSample> poll(long now) {
        long started = System.nanoTime();
        try {
            List<PointSample> samples = new ArrayList<>(driver.poll());
            long elapsedMs = (System.nanoTime() - started) / 1_000_000L;
            ChannelHealth driverHealth = driver.health();
            health = driverHealth == null ? ChannelHealth.ok(elapsedMs, points.size())
                    : new ChannelHealth(driverHealth.state(), driverHealth.devOk(), driverHealth.devFail(),
                            elapsedMs);
            return samples;
        } catch (RuntimeException ex) {
            long elapsedMs = (System.nanoTime() - started) / 1_000_000L;
            health = new ChannelHealth(ChannelHealth.FAILED, 0, points.size(), elapsedMs);
            return points.stream()
                    .map(point -> new PointSample(point.id(), now, null, Quality.COMM_FAIL))
                    .toList();
        }
    }

    public long pollIntervalMillis() {
        int pollSeconds = points.stream()
                .map(GatewayConfig.PointConfig::pollS)
                .filter(seconds -> seconds != null && seconds > 0)
                .mapToInt(Integer::intValue)
                .min()
                .orElse(60);
        return Math.max(1, pollSeconds) * 1000L;
    }

    /** 单点读取（T31 回读确认）：与采集共用驱动，必须串行。 */
    public synchronized Object read(GatewayConfig.PointConfig point) {
        return driver.read(point);
    }

    @Override
    public void close() {
        driver.close();
    }
}
