package com.bms.gateway.core;

import static org.assertj.core.api.Assertions.assertThat;

import com.bms.gateway.config.GatewayProperties;
import com.bms.gateway.driver.DriverFactory;
import com.bms.gateway.driver.DriverPlugin;
import com.bms.gateway.driver.DriverRegistry;
import com.bms.gateway.model.ChannelHealth;
import com.bms.gateway.model.CmdAck;
import com.bms.gateway.model.GatewayConfig;
import com.bms.gateway.model.PointSample;
import com.bms.gateway.model.Quality;
import com.bms.gateway.mqtt.MqttTransport;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * T31 网关端控制执行（mqtt-protocol.md 7、control-safety.md 第 6、7、10 节）。
 */
class CommandExecutorTest {

    private static final long POINT_ID = 9001L;

    private final ObjectMapper mapper = new ObjectMapper();

    private final FakeTransport transport = new FakeTransport();

    private final GatewayProperties properties = properties();

    private final List<CommandExecutor> executors = new ArrayList<>();

    @AfterEach
    void tearDown() {
        executors.forEach(CommandExecutor::close);
    }

    @Test
    void executesWriteAndReportsStagesInOrder() throws Exception {
        FakeDriver driver = new FakeDriver();
        CommandExecutor executor = executor(driver, "BACNET_IP", true, 16D, 30D, false);

        send(executor, 1L, 22.5D, 8, System.currentTimeMillis() + 60_000L, 5L, 0.1D, 2_000L);
        CmdAck terminal = awaitTerminal(1L);

        assertThat(terminal.stage()).isEqualTo(CmdAck.CONFIRMED);
        assertThat(terminal.readback()).isEqualTo(22.5D);
        assertThat(stages(1L)).containsExactly(CmdAck.RECEIVED, CmdAck.WRITTEN, CmdAck.CONFIRMED);
        assertThat(driver.writes).containsExactly(22.5D);
    }

    @Test
    void rejectsExpiredCommandWithoutWriting() throws Exception {
        FakeDriver driver = new FakeDriver();
        CommandExecutor executor = executor(driver, "BACNET_IP", true, 16D, 30D, false);

        send(executor, 2L, 22.0D, 8, System.currentTimeMillis() - 1_000L, 5L, 0.1D, 500L);
        CmdAck terminal = awaitTerminal(2L);

        assertThat(terminal.stage()).isEqualTo(CmdAck.FAILED);
        assertThat(terminal.code()).isEqualTo("EXPIRED");
        assertThat(driver.writes).isEmpty();
    }

    @Test
    void duplicateCmdIdOnlyExecutesOnceAndRepeatsResult() throws Exception {
        FakeDriver driver = new FakeDriver();
        CommandExecutor executor = executor(driver, "BACNET_IP", true, 16D, 30D, false);

        send(executor, 3L, 22.5D, 8, System.currentTimeMillis() + 60_000L, 5L, 0.1D, 2_000L);
        awaitTerminal(3L);
        send(executor, 3L, 22.5D, 8, System.currentTimeMillis() + 60_000L, 5L, 0.1D, 2_000L);
        awaitAckCount(3L, 4);

        assertThat(driver.writes).hasSize(1);
        assertThat(lastAck(3L).stage()).isEqualTo(CmdAck.CONFIRMED);
    }

    @Test
    void rejectsPointThatIsNotWritable() throws Exception {
        FakeDriver driver = new FakeDriver();
        CommandExecutor executor = executor(driver, "BACNET_IP", false, 16D, 30D, false);

        send(executor, 4L, 22.5D, 8, System.currentTimeMillis() + 60_000L, 5L, 0.1D, 500L);

        assertThat(awaitTerminal(4L).code()).isEqualTo("NOT_WRITABLE");
        assertThat(driver.writes).isEmpty();
    }

    @Test
    void rejectsValueOutsideLocalRange() throws Exception {
        FakeDriver driver = new FakeDriver();
        CommandExecutor executor = executor(driver, "BACNET_IP", true, 16D, 30D, false);

        send(executor, 5L, 35.0D, 8, System.currentTimeMillis() + 60_000L, 5L, 0.1D, 500L);

        assertThat(awaitTerminal(5L).code()).isEqualTo("OUT_OF_RANGE");
        assertThat(driver.writes).isEmpty();
    }

    @Test
    void rejectsBacnetPriorityBelowEight() throws Exception {
        FakeDriver driver = new FakeDriver();
        CommandExecutor executor = executor(driver, "BACNET_IP", true, 16D, 30D, false);

        send(executor, 6L, 22.5D, 7, System.currentTimeMillis() + 60_000L, 5L, 0.1D, 500L);

        CmdAck terminal = awaitTerminal(6L);
        assertThat(terminal.code()).isEqualTo("UNSUPPORTED");
        assertThat(terminal.msg()).contains("8~16");
        assertThat(driver.writes).isEmpty();
    }

    @Test
    void rejectsReleaseOnModbus() throws Exception {
        FakeDriver driver = new FakeDriver();
        CommandExecutor executor = executor(driver, "MODBUS_TCP", true, 0D, 100D, false);

        sendRelease(executor, 7L);

        assertThat(awaitTerminal(7L).code()).isEqualTo("UNSUPPORTED");
        assertThat(driver.writes).isEmpty();
    }

    @Test
    void reportsReadbackMismatch() throws Exception {
        FakeDriver driver = new FakeDriver();
        driver.readResult = 18.0D;
        CommandExecutor executor = executor(driver, "BACNET_IP", true, 16D, 30D, false);

        send(executor, 8L, 22.5D, 8, System.currentTimeMillis() + 60_000L, 5L, 0.1D, 80L);

        CmdAck terminal = awaitTerminal(8L);
        assertThat(terminal.stage()).isEqualTo(CmdAck.FAILED);
        assertThat(terminal.code()).isEqualTo("READBACK_MISMATCH");
    }

    @Test
    void reportsReadbackTimeoutWhenNoValue() throws Exception {
        FakeDriver driver = new FakeDriver();
        driver.readNull = true;
        CommandExecutor executor = executor(driver, "BACNET_IP", true, 16D, 30D, false);

        send(executor, 9L, 22.5D, 8, System.currentTimeMillis() + 60_000L, 5L, 0.1D, 80L);

        assertThat(awaitTerminal(9L).code()).isEqualTo("READBACK_TIMEOUT");
    }

    @Test
    void debugModeReturnsSimulatedAckWithoutWriting() throws Exception {
        FakeDriver driver = new FakeDriver();
        CommandExecutor executor = executor(driver, "BACNET_IP", true, 16D, 30D, true);

        send(executor, 10L, 22.5D, 8, System.currentTimeMillis() + 60_000L, 5L, 0.1D, 2_000L);

        CmdAck terminal = awaitTerminal(10L);
        assertThat(terminal.stage()).isEqualTo(CmdAck.CONFIRMED);
        assertThat(terminal.readback()).isEqualTo(22.5D);
        assertThat(driver.writes).isEmpty();
    }

    @Test
    void deviceRejectionIsReportedAsDeviceReject() throws Exception {
        FakeDriver driver = new FakeDriver();
        driver.failure = "write-access-denied";
        CommandExecutor executor = executor(driver, "BACNET_IP", true, 16D, 30D, false);

        send(executor, 11L, 22.5D, 8, System.currentTimeMillis() + 60_000L, 5L, 0.1D, 500L);

        CmdAck terminal = awaitTerminal(11L);
        assertThat(terminal.stage()).isEqualTo(CmdAck.FAILED);
        assertThat(terminal.code()).isEqualTo("DEVICE_REJECT");
    }

    // ---------- 辅助方法 ----------

    private static GatewayProperties properties() {
        GatewayProperties properties = new GatewayProperties();
        properties.setProjectCode("p1");
        properties.setGatewayCode("gw-1");
        return properties;
    }

    private CommandExecutor executor(FakeDriver driver, String protocol, boolean writable, Double min, Double max,
            boolean debug) {
        properties.setDebug(debug);
        RuntimeSnapshot snapshot = RuntimeSnapshot.build(config(protocol, writable, min, max), registry(protocol, driver),
                System.currentTimeMillis());
        CommandExecutor executor = new CommandExecutor(properties, transport, () -> snapshot, mapper,
                Clock.systemUTC());
        executors.add(executor);
        return executor;
    }

    private static DriverRegistry registry(String protocol, FakeDriver driver) {
        return new DriverRegistry(List.of(new DriverFactory() {
            @Override
            public String protocol() {
                return protocol;
            }

            @Override
            public DriverPlugin create() {
                return driver;
            }
        }));
    }

    private static GatewayConfig config(String protocol, boolean writable, Double min, Double max) {
        Map<String, Object> channelParams = new HashMap<>();
        channelParams.put("host", "127.0.0.1");
        GatewayConfig.ChannelConfig channel = new GatewayConfig.ChannelConfig(10L, "ch", protocol, channelParams);
        GatewayConfig.FieldDeviceConfig device = new GatewayConfig.FieldDeviceConfig(20L, 10L, "dev", Map.of(), 60);
        GatewayConfig.PointConfig point = new GatewayConfig.PointConfig(POINT_ID, 20L, "p", "ANALOG", Map.of(),
                null, "degC", null, min, max, null, "POLL", 60, 0.5D, 900, writable, null, true);
        return new GatewayConfig(new GatewayConfig.GatewayInfo(1L, "gw-1", "GW", 1L), List.of(channel),
                List.of(device), List.of(point));
    }

    private void send(CommandExecutor executor, long cmdId, Object value, Integer priority, long expireAt,
            long delayMs, double tolerance, long timeoutMs) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("cmdId", cmdId);
        body.put("pointId", POINT_ID);
        body.put("action", "WRITE");
        body.put("value", value);
        if (priority != null) {
            body.put("priority", priority);
        }
        body.put("expireAt", expireAt);
        body.put("readback", Map.of("delayMs", delayMs, "tolerance", tolerance, "timeoutMs", timeoutMs));
        executor.handle("p1/gw-1/cmd", envelope(body));
    }

    private void sendRelease(CommandExecutor executor, long cmdId) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("cmdId", cmdId);
        body.put("pointId", POINT_ID);
        body.put("action", "RELEASE");
        body.put("priority", 8);
        body.put("expireAt", System.currentTimeMillis() + 60_000L);
        executor.handle("p1/gw-1/cmd", envelope(body));
    }

    private byte[] envelope(Map<String, Object> body) throws Exception {
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("v", 1);
        envelope.put("mid", "01J8Z5B3C7D1E5F9G3H7J1K5M9");
        envelope.put("ts", System.currentTimeMillis());
        envelope.put("type", "cmd");
        envelope.put("body", body);
        return mapper.writeValueAsBytes(envelope);
    }

    private List<CmdAck> acks(long cmdId) {
        List<CmdAck> result = new ArrayList<>();
        for (byte[] payload : transport.to("p1/gw-1/cmd/ack")) {
            try {
                JsonNode root = mapper.readTree(payload);
                if (root.path("body").path("cmdId").asLong() == cmdId) {
                    result.add(mapper.treeToValue(root.path("body"), CmdAck.class));
                }
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
        }
        return result;
    }

    private List<String> stages(long cmdId) {
        return acks(cmdId).stream().map(CmdAck::stage).toList();
    }

    private CmdAck lastAck(long cmdId) {
        List<CmdAck> all = acks(cmdId);
        assertThat(all).isNotEmpty();
        return all.get(all.size() - 1);
    }

    private CmdAck awaitTerminal(long cmdId) {
        long deadline = System.currentTimeMillis() + 5_000L;
        while (System.currentTimeMillis() < deadline) {
            for (CmdAck ack : acks(cmdId)) {
                if (ack.terminal()) {
                    return ack;
                }
            }
            sleep();
        }
        throw new AssertionError("等待指令终态回执超时 cmdId=" + cmdId);
    }

    private void awaitAckCount(long cmdId, int count) {
        long deadline = System.currentTimeMillis() + 5_000L;
        while (System.currentTimeMillis() < deadline) {
            if (acks(cmdId).size() >= count) {
                return;
            }
            sleep();
        }
        throw new AssertionError("等待回执数量超时 cmdId=" + cmdId);
    }

    private static void sleep() {
        try {
            Thread.sleep(10L);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new AssertionError("测试被中断", ex);
        }
    }

    private static final class FakeTransport implements MqttTransport {

        private final List<Published> published = new CopyOnWriteArrayList<>();

        @Override
        public void connect(Listener listener) {
            listener.connected(false);
        }

        @Override
        public boolean isConnected() {
            return true;
        }

        @Override
        public void publish(String topic, byte[] payload, boolean retain, PublishCallback callback) {
            published.add(new Published(topic, payload));
            callback.completed();
        }

        @Override
        public void subscribe(String topic, MessageConsumer consumer) {
        }

        @Override
        public void disconnect() {
        }

        List<byte[]> to(String topic) {
            return published.stream().filter(item -> item.topic().equals(topic)).map(Published::payload).toList();
        }
    }

    private record Published(String topic, byte[] payload) {
    }

    private static final class FakeDriver implements DriverPlugin {

        private final List<Object> writes = new CopyOnWriteArrayList<>();

        private volatile Object value;

        private volatile Object readResult;

        private volatile boolean readNull;

        private volatile String failure;

        @Override
        public void open(GatewayConfig.ChannelConfig channel, List<GatewayConfig.FieldDeviceConfig> devices,
                List<GatewayConfig.PointConfig> points) {
        }

        @Override
        public List<PointSample> poll() {
            return List.of(new PointSample(POINT_ID, System.currentTimeMillis(), value, Quality.GOOD));
        }

        @Override
        public void write(GatewayConfig.PointConfig point, Object newValue, Integer priority) {
            if (failure != null) {
                throw new IllegalStateException(failure);
            }
            writes.add(newValue);
            value = newValue;
        }

        @Override
        public Object read(GatewayConfig.PointConfig point) {
            if (readNull) {
                return null;
            }
            return readResult != null ? readResult : value;
        }

        @Override
        public void release(GatewayConfig.PointConfig point, Integer priority) {
            writes.add(null);
            value = null;
        }

        @Override
        public ChannelHealth health() {
            return ChannelHealth.ok(1, 1);
        }

        @Override
        public void close() {
        }
    }
}
