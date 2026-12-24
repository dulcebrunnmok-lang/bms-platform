package com.bms.gateway.core;

import com.bms.gateway.backfill.BackfillStore;
import com.bms.gateway.config.GatewayProperties;
import com.bms.gateway.driver.DriverRegistry;
import com.bms.gateway.model.ChannelHealth;
import com.bms.gateway.model.ConfigAck;
import com.bms.gateway.model.Envelope;
import com.bms.gateway.model.GatewayConfig;
import com.bms.gateway.model.PointSample;
import com.bms.gateway.model.Quality;
import com.bms.gateway.model.StatusBody;
import com.bms.gateway.mqtt.MqttTransport;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 网关运行时（T21）：MQTT 上下线、配置拉取与原子切换、采集与上报、断线缓存与补传、状态心跳。
 *
 * <p>采集线程只读取 {@link #snapshot} 的当前引用；配置切换先构建完整的新快照，再原子替换，
 * 因此切换期间不中断采集。
 */
public final class GatewayAgent implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(GatewayAgent.class);

    private final GatewayProperties properties;

    private final MqttTransport transport;

    private final ConfigClient configClient;

    private final DriverRegistry drivers;

    private final BackfillStore store;

    private final ObjectMapper objectMapper;

    private final Clock clock;

    private final ConfigValidator validator = new ConfigValidator();

    private final DataBatcher batcher;

    private final CommandExecutor commandExecutor;

    private final AtomicReference<RuntimeSnapshot> snapshot = new AtomicReference<>();

    private final AtomicLong appliedConfigVersion = new AtomicLong();

    private final AtomicLong clockOffsetMs = new AtomicLong();

    private final AtomicBoolean online = new AtomicBoolean();

    private final AtomicBoolean backfillRunning = new AtomicBoolean();

    private final Object configLock = new Object();

    private final long startedAt;

    private final ScheduledExecutorService scheduler;

    private volatile boolean running;

    public GatewayAgent(GatewayProperties properties, MqttTransport transport, ConfigClient configClient,
            DriverRegistry drivers, BackfillStore store, ObjectMapper objectMapper, Clock clock) {
        this.properties = properties;
        this.transport = transport;
        this.configClient = configClient;
        this.drivers = drivers;
        this.store = store;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.startedAt = clock.millis();
        this.batcher = new DataBatcher(properties.getBatch().getMaxPoints(),
                properties.getBatch().getFlushInterval().toMillis());
        this.commandExecutor = new CommandExecutor(properties, transport, this::currentSnapshot, objectMapper, clock);
        this.scheduler = Executors.newScheduledThreadPool(3, daemonFactory());
    }

    /** 启动：清理过期缓存、连接 MQTT、启动采集/心跳/重连任务。 */
    public void start() {
        running = true;
        store.purgeOlderThan(clock.millis() - properties.getBackfillRetention().toMillis());
        scheduler.execute(this::connectQuietly);
        scheduler.scheduleWithFixedDelay(this::connectQuietly, 10, 10, TimeUnit.SECONDS);
        scheduler.scheduleWithFixedDelay(this::pollAndFlush, 200, 200, TimeUnit.MILLISECONDS);
        long statusMillis = Math.max(1000, properties.getStatusInterval().toMillis());
        scheduler.scheduleWithFixedDelay(this::heartbeat, statusMillis, statusMillis, TimeUnit.MILLISECONDS);
        scheduler.scheduleWithFixedDelay(this::purgeCache, 1, 1, TimeUnit.HOURS);
    }

    public void stop() {
        running = false;
        try {
            flush(clock.millis(), true);
        } catch (RuntimeException ex) {
            log.warn("退出前刷新数据失败", ex);
        }
        if (transport.isConnected()) {
            publishStatus(StatusBody.OFFLINE, StatusBody.REASON_SHUTDOWN);
        }
        commandExecutor.close();
        transport.disconnect();
        scheduler.shutdownNow();
        RuntimeSnapshot current = snapshot.getAndSet(null);
        if (current != null) {
            current.close();
        }
        store.close();
    }

    @Override
    public void close() {
        stop();
    }

    private void connectQuietly() {
        if (!running || transport.isConnected()) {
            return;
        }
        try {
            transport.connect(new TransportListener());
        } catch (RuntimeException ex) {
            log.warn("MQTT 连接失败，10 秒后重试：{}", ex.getMessage());
        }
    }

    private final class TransportListener implements MqttTransport.Listener {

        @Override
        public void connected(boolean reconnect) {
            online.set(true);
            transport.subscribe(properties.topicPrefix() + "/config", GatewayAgent.this::onConfigMessage);
            transport.subscribe(properties.topicPrefix() + "/cmd", commandExecutor::handle);
            publishStatus(StatusBody.ONLINE, null);
            scheduler.execute(() -> pullAndApply(appliedConfigVersion.get()));
            scheduler.execute(GatewayAgent.this::backfillLoop);
        }

        @Override
        public void disconnected(Throwable cause) {
            online.set(false);
            log.warn("MQTT 已断开，进入本地缓存模式：{}", cause == null ? "unknown" : cause.getMessage());
        }
    }

    private void onConfigMessage(String topic, byte[] payload) {
        try {
            JsonNode root = objectMapper.readTree(payload);
            if (!"config".equals(root.path("type").asText())) {
                return;
            }
            long version = root.path("body").path("version").asLong(0);
            if (version > appliedConfigVersion.get()) {
                pullAndApply(version);
            }
        } catch (IOException ex) {
            log.warn("配置通知解析失败：{}", ex.getMessage());
        }
    }

    /** 拉取并原子切换配置；失败保留旧配置并回执 REJECTED。 */
    public boolean pullAndApply(long knownVersion) {
        synchronized (configLock) {
            try {
                ConfigClient.FetchResult result = configClient.fetch(knownVersion);
                GatewayConfig config = result.config();
                if (config == null || config.gateway() == null) {
                    throw new ConfigValidator.RejectedException(List.of(
                            new ConfigAck.Error(null, "CONFIG_INVALID", "平台返回空配置")));
                }
                if (config.gateway().configVersion() <= appliedConfigVersion.get()) {
                    return false;
                }
                if (result.serverTimeMs() > 0) {
                    clockOffsetMs.set(result.serverTimeMs() - clock.millis());
                }
                ConfigValidator.Result validated = validator.validate(config, drivers);
                long now = clock.millis();
                flush(now, true);
                RuntimeSnapshot newSnapshot = RuntimeSnapshot.build(validated.config(), drivers, now);
                RuntimeSnapshot old = snapshot.getAndSet(newSnapshot);
                appliedConfigVersion.set(newSnapshot.configVersion());
                if (old != null) {
                    old.close();
                }
                publishAck(new ConfigAck(validated.config().gateway().configVersion(),
                        validated.partial() ? ConfigAck.PARTIAL : ConfigAck.APPLIED, validated.errors()));
                publishStatus(StatusBody.ONLINE, null);
                log.info("配置已切换：version={} points={}", newSnapshot.configVersion(),
                        newSnapshot.pointCount());
                return true;
            } catch (ConfigValidator.RejectedException ex) {
                publishAck(new ConfigAck(knownVersion, ConfigAck.REJECTED, ex.errors()));
                log.warn("配置被拒绝，继续使用旧配置：{}", ex.getMessage());
                return false;
            } catch (ConfigClient.ConfigFetchException ex) {
                publishAck(new ConfigAck(knownVersion, ConfigAck.REJECTED,
                        List.of(new ConfigAck.Error(null, ex.code(), ex.getMessage()))));
                log.warn("配置拉取失败：{}", ex.getMessage());
                return false;
            } catch (IOException | InterruptedException ex) {
                if (ex instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                log.warn("配置拉取异常：{}", ex.getMessage());
                return false;
            }
        }
    }

    void pollAndFlush() {
        RuntimeSnapshot current = snapshot.get();
        if (current == null) {
            return;
        }
        long now = clock.millis();
        current.poll(now, (channel, sample) -> {
            PointRuntime runtime = current.point(sample.pointId());
            if (runtime != null && runtime.accept(sample, now)) {
                batcher.add(sample, current.configVersion(), now);
            }
        });
        flush(now, false);
    }

    /** 发送可用的数据批次；离线或发送失败时写入断线缓存。 */
    public void flush(long now, boolean force) {
        for (DataBatcher.Batch batch : batcher.drain(now, force)) {
            byte[] payload = dataPayload(batch, false);
            publishOrStore(payload, batch.samples().size());
        }
    }

    private void publishOrStore(byte[] payload, int points) {
        if (!transport.isConnected() || !online.get()) {
            store.append(new String(payload, java.nio.charset.StandardCharsets.UTF_8), points,
                    clock.millis());
            return;
        }
        transport.publish(properties.topicPrefix() + "/data", payload, false,
                new MqttTransport.PublishCallback() {
                    @Override
                    public void completed() {
                        // QoS1 已确认，无需额外处理
                    }

                    @Override
                    public void failed(Throwable cause) {
                        store.append(new String(payload, java.nio.charset.StandardCharsets.UTF_8), points,
                                clock.millis());
                    }
                });
    }

    private byte[] dataPayload(DataBatcher.Batch batch, boolean backfill) {
        List<List<Object>> points = new ArrayList<>(batch.samples().size());
        for (PointSample sample : batch.samples()) {
            points.add(new ArrayList<>(Arrays.asList(sample.pointId(), sample.ts(), sample.value(),
                    sample.quality())));
        }
        Map<String, Object> body = Map.of("cfgVer", batch.configVersion(), "bf", backfill, "pts", points);
        Envelope envelope = Envelope.of(Ulid.next(), clock.millis(), "data", body);
        try {
            return objectMapper.writeValueAsBytes(envelope);
        } catch (IOException ex) {
            throw new IllegalStateException("序列化数据消息失败", ex);
        }
    }

    /** 补传：实时数据优先，按 2000 点/秒限速，收到 PUBACK 后删除缓存。 */
    private void backfillLoop() {
        if (!backfillRunning.compareAndSet(false, true)) {
            return;
        }
        try {
            while (running && transport.isConnected()) {
                List<BackfillStore.StoredBatch> pending = store.pending(20);
                if (pending.isEmpty()) {
                    return;
                }
                for (BackfillStore.StoredBatch batch : pending) {
                    if (!running || !transport.isConnected()) {
                        return;
                    }
                    if (!publishBackfill(batch)) {
                        return;
                    }
                    store.delete(batch.id());
                    sleepForRate(batch.points());
                }
            }
        } finally {
            backfillRunning.set(false);
        }
    }

    private boolean publishBackfill(BackfillStore.StoredBatch batch) {
        byte[] payload;
        try {
            payload = markBackfill(batch.payload());
        } catch (IOException ex) {
            log.error("补传数据解析失败，丢弃缓存批次 {}：{}", batch.id(), ex.getMessage());
            store.delete(batch.id());
            return true;
        }
        CountDownLatch latch = new CountDownLatch(1);
        AtomicBoolean success = new AtomicBoolean();
        transport.publish(properties.topicPrefix() + "/data", payload, false,
                new MqttTransport.PublishCallback() {
                    @Override
                    public void completed() {
                        success.set(true);
                        latch.countDown();
                    }

                    @Override
                    public void failed(Throwable cause) {
                        latch.countDown();
                    }
                });
        try {
            if (!latch.await(15, TimeUnit.SECONDS)) {
                return false;
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return false;
        }
        return success.get();
    }

    private byte[] markBackfill(String payload) throws IOException {
        JsonNode root = objectMapper.readTree(payload);
        if (!(root instanceof ObjectNode objectRoot)) {
            throw new IOException("缓存数据不是 JSON 对象");
        }
        JsonNode bodyNode = objectRoot.get("body");
        if (!(bodyNode instanceof ObjectNode body)) {
            throw new IOException("缓存数据缺少 body");
        }
        body.put("bf", true);
        JsonNode ptsNode = body.get("pts");
        if (ptsNode instanceof ArrayNode points) {
            for (JsonNode point : points) {
                if (point instanceof ArrayNode array && array.size() >= 4) {
                    int quality = array.get(3).asInt(0) | Quality.BACKFILL;
                    array.set(3, com.fasterxml.jackson.databind.node.IntNode.valueOf(quality));
                }
            }
        }
        return objectMapper.writeValueAsBytes(objectRoot);
    }

    private void sleepForRate(int points) {
        int rate = Math.max(1, properties.getBackfillRatePerSecond());
        long millis = Math.min(1000, Math.max(1, points * 1000L / rate));
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private void heartbeat() {
        if (online.get()) {
            publishStatus(StatusBody.ONLINE, null);
        }
    }

    private void purgeCache() {
        int removed = store.purgeOlderThan(clock.millis() - properties.getBackfillRetention().toMillis());
        if (removed > 0) {
            log.warn("断线缓存超过 {} 保留时长，淘汰 {} 批", properties.getBackfillRetention(), removed);
        }
    }

    private void publishStatus(String state, String reason) {
        StatusBody body = statusBody(state, reason);
        try {
            transport.publish(properties.topicPrefix() + "/status",
                    objectMapper.writeValueAsBytes(Envelope.of(Ulid.next(), clock.millis(), "status", body)),
                    true, noop());
        } catch (IOException ex) {
            log.warn("状态上报失败：{}", ex.getMessage());
        }
    }

    private void publishAck(ConfigAck ack) {
        if (!transport.isConnected()) {
            return;
        }
        try {
            transport.publish(properties.topicPrefix() + "/config/ack",
                    objectMapper.writeValueAsBytes(Envelope.of(Ulid.next(), clock.millis(), "configAck", ack)),
                    false, noop());
        } catch (IOException ex) {
            log.warn("配置回执发送失败：{}", ex.getMessage());
        }
    }

    /** 生成心跳内容（包内可见，便于单元测试）。 */
    StatusBody statusBody(String state, String reason) {
        RuntimeSnapshot current = snapshot.get();
        List<StatusBody.ChannelStatus> channels = new ArrayList<>();
        if (current != null) {
            for (ChannelRuntime channel : current.channels()) {
                ChannelHealth health = channel.health();
                channels.add(new StatusBody.ChannelStatus(channel.config().id(), health.state(),
                        health.devOk(), health.devFail(), health.pollCycleMs()));
            }
        }
        Runtime runtime = Runtime.getRuntime();
        double memPct = 100.0 * (runtime.totalMemory() - runtime.freeMemory()) / runtime.maxMemory();
        double cpuPct = cpuPercent();
        return new StatusBody(state, reason, softwareVersion(), appliedConfigVersion.get(),
                clockOffsetMs.get(), (clock.millis() - startedAt) / 1000,
                cpuPct, Math.round(memPct * 10) / 10.0, diskPercent(), store.countPoints(), channels);
    }

    private static double cpuPercent() {
        java.lang.management.OperatingSystemMXBean bean = ManagementFactory.getOperatingSystemMXBean();
        if (bean instanceof com.sun.management.OperatingSystemMXBean extended) {
            double load = extended.getCpuLoad();
            return load < 0 ? 0.0 : Math.round(load * 1000) / 10.0;
        }
        return 0.0;
    }

    private double diskPercent() {
        try {
            FileStore fileStore = Files.getFileStore(properties.getDataDir().toAbsolutePath());
            long total = fileStore.getTotalSpace();
            if (total <= 0) {
                return 0.0;
            }
            long used = total - fileStore.getUsableSpace();
            return Math.round(1000.0 * used / total) / 10.0;
        } catch (IOException ex) {
            return 0.0;
        }
    }

    private static String softwareVersion() {
        String version = GatewayAgent.class.getPackage().getImplementationVersion();
        return version == null ? "dev" : version;
    }

    private static MqttTransport.PublishCallback noop() {
        return new MqttTransport.PublishCallback() {
            @Override
            public void completed() {
            }

            @Override
            public void failed(Throwable cause) {
            }
        };
    }

    private static ThreadFactory daemonFactory() {
        return runnable -> {
            Thread thread = new Thread(runnable, "gateway-agent");
            thread.setDaemon(true);
            return thread;
        };
    }

    /** 测试辅助：断线缓存。 */
    BackfillStore store() {
        return store;
    }

    /** 测试辅助：当前生效配置版本。 */
    public long appliedConfigVersion() {
        return appliedConfigVersion.get();
    }

    /** 测试辅助：当前快照是否已加载。 */
    public boolean hasConfig() {
        return snapshot.get() != null;
    }

    /** 当前生效快照（控制执行读取点位与驱动）。 */
    public RuntimeSnapshot currentSnapshot() {
        return snapshot.get();
    }

    /** 测试辅助：等待异步任务完成（例如配置拉取、补传）。 */
    public void awaitScheduler(Duration timeout) {
        try {
            scheduler.submit(() -> {
            }).get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (Exception ex) {
            throw new IllegalStateException("等待网关任务失败", ex);
        }
    }
}
