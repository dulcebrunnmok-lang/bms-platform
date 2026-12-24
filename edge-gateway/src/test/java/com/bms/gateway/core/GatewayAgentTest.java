package com.bms.gateway.core;

import static org.assertj.core.api.Assertions.assertThat;

import com.bms.gateway.backfill.BackfillStore;
import com.bms.gateway.config.GatewayProperties;
import com.bms.gateway.driver.DriverFactory;
import com.bms.gateway.driver.DriverPlugin;
import com.bms.gateway.driver.DriverRegistry;
import com.bms.gateway.model.ChannelHealth;
import com.bms.gateway.model.GatewayConfig;
import com.bms.gateway.model.PointSample;
import com.bms.gateway.model.Quality;
import com.bms.gateway.mqtt.MqttTransport;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GatewayAgentTest {

    private static final long START_MILLIS = 1_700_000_000_000L;

    @TempDir
    Path tempDir;

    private final ObjectMapper mapper = new ObjectMapper();

    private final AtomicReference<byte[]> configPayload = new AtomicReference<>();

    private final AtomicInteger configStatus = new AtomicInteger(200);

    private HttpServer server;

    private FakeTransport transport;

    private FakeFactory factory;

    private MutableClock clock;

    private GatewayAgent agent;

    @BeforeEach
    void setUp() throws IOException {
        configPayload.set(mapper.writeValueAsBytes(validConfig(1, List.of(point(9001)))));
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/gw-api/v1/config", exchange -> {
            int status = configStatus.get();
            byte[] body = status == 200 ? configPayload.get()
                    : "{}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        clock = new MutableClock(START_MILLIS);
    }

    @AfterEach
    void tearDown() {
        if (agent != null) {
            try {
                agent.stop();
            } catch (RuntimeException ignored) {
                // 测试结束清理
            }
        }
        server.stop(0);
    }

    @Test
    void connectsPullsConfigAndReportsData() throws IOException {
        startAgent();
        await("配置生效", () -> agent.appliedConfigVersion() == 1);
        assertThat(agent.hasConfig()).isTrue();

        List<JsonNode> acks = messages("config/ack");
        assertThat(acks).isNotEmpty();
        assertThat(acks.get(acks.size() - 1).path("body").path("result").asText())
                .isEqualTo("APPLIED");
        assertThat(acks.get(acks.size() - 1).path("body").path("version").asLong()).isEqualTo(1);

        List<Published> statuses = transport.to(topic("status"));
        assertThat(statuses).isNotEmpty();
        await("状态上报", () -> {
            try {
                return mapper.readTree(transport.to(topic("status"))
                        .get(transport.to(topic("status")).size() - 1).payload())
                        .path("body").path("appliedCfgVer").asLong() == 1;
            } catch (IOException ex) {
                return false;
            }
        });
        Published online = transport.to(topic("status"))
                .get(transport.to(topic("status")).size() - 1);
        assertThat(online.retain()).isTrue();
        JsonNode status = mapper.readTree(online.payload());
        assertThat(status.path("body").path("state").asText()).isEqualTo("ONLINE");
        assertThat(status.path("body").path("appliedCfgVer").asLong()).isEqualTo(1);
        assertThat(status.path("body").path("channels")).hasSize(1);

        clock.advance(Duration.ofSeconds(61));
        agent.pollAndFlush();
        agent.flush(clock.millis(), true);
        await("数据上报", () -> !messages("data").isEmpty());

        JsonNode body = messages("data").get(0).path("body");
        assertThat(body.path("cfgVer").asLong()).isEqualTo(1);
        assertThat(body.path("bf").asBoolean()).isFalse();
        assertThat(body.path("pts")).hasSize(1);
        assertThat(body.path("pts").get(0).get(0).asLong()).isEqualTo(9001);
        assertThat(body.path("pts").get(0).get(1).asLong()).isGreaterThan(0);
    }

    @Test
    void buffersOfflineDataAndBackfillsWithBackfillQuality() throws IOException {
        startAgent();
        await("配置生效", () -> agent.appliedConfigVersion() == 1);
        clock.advance(Duration.ofSeconds(61));
        agent.pollAndFlush();
        agent.flush(clock.millis(), true);
        await("首条实时数据", () -> !messages("data").isEmpty());
        int realtimeBefore = messages("data").size();

        transport.down();
        factory.created().get(0).setValue(9001, 25.0);
        clock.advance(Duration.ofSeconds(61));
        agent.pollAndFlush();
        agent.flush(clock.millis(), true);
        await("离线缓存写入", () -> storePoints() > 0);
        assertThat(messages("data")).hasSize(realtimeBefore);

        transport.up();
        await("补传完成", () -> messages("data").stream()
                .anyMatch(node -> node.path("body").path("bf").asBoolean()));

        JsonNode backfill = messages("data").stream()
                .filter(node -> node.path("body").path("bf").asBoolean())
                .findFirst().orElseThrow();
        assertThat(backfill.path("body").path("cfgVer").asLong()).isEqualTo(1);
        JsonNode pointArray = backfill.path("body").path("pts").get(0);
        assertThat(pointArray.get(0).asLong()).isEqualTo(9001);
        assertThat(pointArray.get(3).asInt() & Quality.BACKFILL)
                .isEqualTo(Quality.BACKFILL);

        await("缓存清空", () -> storePoints() == 0);
        agent.stop();
        agent = null;
        try (BackfillStore reopened = new BackfillStore(tempDir.resolve("data"))) {
            assertThat(reopened.countPoints()).isZero();
        }
    }

    @Test
    void switchesConfigAtomicallyAndKeepsPolling() throws IOException {
        startAgent();
        await("配置生效", () -> agent.appliedConfigVersion() == 1);
        assertThat(factory.created()).hasSize(1);

        configPayload.set(mapper.writeValueAsBytes(
                validConfig(2, List.of(point(9001), point(9002)))));
        transport.deliver(topic("config"), mapper.writeValueAsBytes(configNotice(2)));

        await("新配置生效", () -> agent.appliedConfigVersion() == 2);
        assertThat(factory.created()).hasSize(2);
        assertThat(factory.created().get(0).closedCount()).isEqualTo(1);

        JsonNode lastAck = last("config/ack");
        assertThat(lastAck.path("body").path("result").asText()).isEqualTo("APPLIED");
        assertThat(lastAck.path("body").path("version").asLong()).isEqualTo(2);

        clock.advance(Duration.ofSeconds(61));
        agent.pollAndFlush();
        agent.flush(clock.millis(), true);
        await("切换后继续采集", () -> messages("data").stream()
                .anyMatch(node -> node.path("body").path("cfgVer").asLong() == 2));
        JsonNode switched = messages("data").stream()
                .filter(node -> node.path("body").path("cfgVer").asLong() == 2)
                .findFirst().orElseThrow();
        assertThat(switched.path("body").path("pts")).hasSize(2);
    }

    @Test
    void rejectsInvalidConfigAndKeepsOldVersion() throws IOException {
        startAgent();
        await("配置生效", () -> agent.appliedConfigVersion() == 1);

        Map<String, Object> invalid = validConfig(2, List.of(point(9001)));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> channels = (List<Map<String, Object>>) invalid.get("channels");
        channels.get(0).put("protocol", "UNKNOWN");
        configPayload.set(mapper.writeValueAsBytes(invalid));
        transport.deliver(topic("config"), mapper.writeValueAsBytes(configNotice(2)));

        await("配置被拒绝", () -> messages("config/ack").stream()
                .anyMatch(node -> "REJECTED".equals(node.path("body").path("result").asText())));
        assertThat(agent.appliedConfigVersion()).isEqualTo(1);

        JsonNode rejected = messages("config/ack").stream()
                .filter(node -> "REJECTED".equals(node.path("body").path("result").asText()))
                .findFirst().orElseThrow();
        assertThat(rejected.path("body").path("errors").get(0).path("code").asText())
                .isEqualTo("PROTOCOL_UNSUPPORTED");

        clock.advance(Duration.ofSeconds(61));
        agent.pollAndFlush();
        agent.flush(clock.millis(), true);
        await("继续使用旧配置采集", () -> !messages("data").isEmpty());
        assertThat(messages("data").get(messages("data").size() - 1).path("body").path("cfgVer").asLong())
                .isEqualTo(1);
    }

    @Test
    void reportsCertificateRejectionWhenPlatformReturns401() throws IOException {
        configStatus.set(401);
        startAgent();

        await("证书拒绝回执", () -> messages("config/ack").stream()
                .anyMatch(node -> "REJECTED".equals(node.path("body").path("result").asText())));
        assertThat(agent.hasConfig()).isFalse();
        JsonNode rejected = messages("config/ack").get(0);
        assertThat(rejected.path("body").path("errors").get(0).path("code").asText())
                .isEqualTo("CERT_UNAUTHORIZED");
    }

    private void startAgent() {
        GatewayProperties properties = new GatewayProperties();
        properties.setPlatformBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
        properties.setDataDir(tempDir.resolve("data"));
        properties.getBatch().setMaxPoints(1000);
        properties.getBatch().setFlushInterval(Duration.ofMillis(1));
        properties.setStatusInterval(Duration.ofSeconds(1));
        transport = new FakeTransport();
        factory = new FakeFactory();
        agent = new GatewayAgent(properties, transport, new ConfigClient(properties, mapper),
                new DriverRegistry(List.of(factory)), new BackfillStore(properties.getDataDir()), mapper,
                clock);
        agent.start();
    }

    private long storePoints() {
        return agent.store().countPoints();
    }

    private String topic(String suffix) {
        return "p1/gw-1/" + suffix;
    }

    private List<JsonNode> messages(String suffix) {
        List<JsonNode> result = new ArrayList<>();
        for (Published published : transport.to(topic(suffix))) {
            try {
                result.add(mapper.readTree(published.payload()));
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
        }
        return result;
    }

    private JsonNode last(String suffix) {
        List<JsonNode> all = messages(suffix);
        assertThat(all).isNotEmpty();
        return all.get(all.size() - 1);
    }

    private static void await(String what, BooleanSupplier condition) {
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (System.nanoTime() < deadline) {
            if (condition.getAsBoolean()) {
                return;
            }
            try {
                Thread.sleep(20);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new AssertionError("等待被中断：" + what);
            }
        }
        throw new AssertionError("等待超时：" + what);
    }

    private static Map<String, Object> validConfig(int version, List<Map<String, Object>> points) {
        Map<String, Object> gateway = new HashMap<>();
        gateway.put("id", 1);
        gateway.put("code", "gw-1");
        gateway.put("name", "GW");
        gateway.put("configVersion", version);

        Map<String, Object> channel = new HashMap<>();
        channel.put("id", 10);
        channel.put("name", "ch");
        channel.put("protocol", "BACNET_IP");
        channel.put("params", Map.of("udpPort", 47808));

        Map<String, Object> device = new HashMap<>();
        device.put("id", 20);
        device.put("channelId", 10);
        device.put("name", "dev");
        device.put("address", Map.of("deviceInstance", 1001));

        Map<String, Object> config = new HashMap<>();
        config.put("gateway", gateway);
        config.put("channels", new ArrayList<>(List.of(channel)));
        config.put("fieldDevices", List.of(device));
        config.put("points", points);
        return config;
    }

    private static Map<String, Object> point(long id) {
        Map<String, Object> point = new HashMap<>();
        point.put("id", id);
        point.put("fieldDeviceId", 20);
        point.put("name", "p" + id);
        point.put("valueType", "ANALOG");
        point.put("address", Map.of("objectType", "analogInput", "instance", 1));
        point.put("acquireMode", "POLL");
        point.put("pollS", 60);
        point.put("storeDeadband", 0.5);
        point.put("heartbeatS", 900);
        point.put("writable", false);
        point.put("enabled", true);
        return point;
    }

    private static Map<String, Object> configNotice(int version) {
        return Map.of("v", 1, "mid", "m-" + version, "ts", START_MILLIS, "type", "config",
                "body", Map.of("version", version));
    }

    private record Published(String topic, byte[] payload, boolean retain) {
    }

    private static final class FakeTransport implements MqttTransport {

        private final List<Published> published = new CopyOnWriteArrayList<>();

        private final Map<String, MessageConsumer> consumers = new ConcurrentHashMap<>();

        private volatile Listener listener;

        private volatile boolean connected;

        @Override
        public void connect(Listener newListener) {
            this.listener = newListener;
            this.connected = true;
            newListener.connected(false);
        }

        @Override
        public boolean isConnected() {
            return connected;
        }

        @Override
        public void publish(String topic, byte[] payload, boolean retain, PublishCallback callback) {
            if (!connected) {
                callback.failed(new IllegalStateException("MQTT 未连接"));
                return;
            }
            published.add(new Published(topic, payload, retain));
            callback.completed();
        }

        @Override
        public void subscribe(String topic, MessageConsumer consumer) {
            consumers.put(topic, consumer);
        }

        @Override
        public void disconnect() {
            connected = false;
        }

        void down() {
            connected = false;
            if (listener != null) {
                listener.disconnected(new IllegalStateException("network down"));
            }
        }

        void up() {
            connected = true;
            if (listener != null) {
                listener.connected(true);
            }
        }

        void deliver(String topic, byte[] payload) {
            MessageConsumer consumer = consumers.get(topic);
            if (consumer == null) {
                throw new IllegalStateException("没有订阅：" + topic);
            }
            consumer.accept(topic, payload);
        }

        List<Published> to(String topic) {
            return published.stream().filter(item -> item.topic().equals(topic)).toList();
        }
    }

    private static final class FakeFactory implements DriverFactory {

        private final List<FakeDriver> created = new CopyOnWriteArrayList<>();

        @Override
        public String protocol() {
            return "BACNET_IP";
        }

        @Override
        public DriverPlugin create() {
            FakeDriver driver = new FakeDriver();
            created.add(driver);
            return driver;
        }

        List<FakeDriver> created() {
            return created;
        }
    }

    private static final class FakeDriver implements DriverPlugin {

        private final AtomicInteger closed = new AtomicInteger();

        private final Map<Long, Object> values = new ConcurrentHashMap<>();

        private volatile List<GatewayConfig.PointConfig> points = List.of();

        void setValue(long pointId, Object value) {
            values.put(pointId, value);
        }

        @Override
        public void open(GatewayConfig.ChannelConfig channel,
                List<GatewayConfig.FieldDeviceConfig> devices, List<GatewayConfig.PointConfig> pointList) {
            this.points = List.copyOf(pointList);
        }

        @Override
        public List<PointSample> poll() {
            return points.stream()
                    .map(point -> new PointSample(point.id(), System.currentTimeMillis(),
                            values.getOrDefault(point.id(), 20.0), Quality.GOOD))
                    .toList();
        }

        @Override
        public void write(GatewayConfig.PointConfig point, Object value, Integer priority) {
        }

        @Override
        public Object read(GatewayConfig.PointConfig point) {
            return values.get(point.id());
        }

        @Override
        public void release(GatewayConfig.PointConfig point, Integer priority) {
        }

        @Override
        public ChannelHealth health() {
            return ChannelHealth.ok(1, points.size());
        }

        @Override
        public void close() {
            closed.incrementAndGet();
        }

        int closedCount() {
            return closed.get();
        }
    }

    private static final class MutableClock extends Clock {

        private final AtomicLong millis;

        private final ZoneId zone = ZoneOffset.UTC;

        MutableClock(long initialMillis) {
            this.millis = new AtomicLong(initialMillis);
        }

        void advance(Duration duration) {
            millis.addAndGet(duration.toMillis());
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId newZone) {
            return this;
        }

        @Override
        public Instant instant() {
            return Instant.ofEpochMilli(millis.get());
        }
    }
}
