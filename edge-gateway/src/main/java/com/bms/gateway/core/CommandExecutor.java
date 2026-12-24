package com.bms.gateway.core;

import com.bms.gateway.config.GatewayProperties;
import com.bms.gateway.driver.DriverPlugin;
import com.bms.gateway.model.CmdAck;
import com.bms.gateway.model.CmdCommand;
import com.bms.gateway.model.Envelope;
import com.bms.gateway.model.GatewayConfig;
import com.bms.gateway.mqtt.MqttTransport;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 网关端控制执行（T31、mqtt-protocol.md 7、control-safety.md 第 6、7 节）：
 * 过期检查、cmdId 去重、本地纵深校验、BACnet 优先级硬编码校验、写入、回读确认与分阶段回执。
 *
 * <p>安全原则（宁可拒绝，不可误控）：
 * <ul>
 *   <li>超过 {@code expireAt} 一律拒绝，不在本地排队；</li>
 *   <li>即使平台校验已通过，仍在网关本地再次校验可写与取值范围；</li>
 *   <li>BACnet 优先级 1~7 硬编码拒绝；</li>
 *   <li>同一点位的指令串行执行；</li>
 *   <li>调试模式只记录日志并返回模拟回执，不真正写现场设备。</li>
 * </ul>
 */
public final class CommandExecutor implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(CommandExecutor.class);

    private static final int DEDUP_CAPACITY = 1000;

    private static final String PROTOCOL_BACNET = "BACNET_IP";

    private final GatewayProperties properties;

    private final MqttTransport transport;

    private final Supplier<RuntimeSnapshot> snapshotSupplier;

    private final ObjectMapper objectMapper;

    private final Clock clock;

    private final ExecutorService workers;

    /** 最近处理的指令结果（按 cmdId 去重，超过容量淘汰最旧）。 */
    private final Map<Long, CmdAck> results = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, CmdAck> eldest) {
            return size() > DEDUP_CAPACITY;
        }
    };

    private final Set<Long> inFlight = ConcurrentHashMap.newKeySet();

    private final Map<Long, Object> pointLocks = new ConcurrentHashMap<>();

    public CommandExecutor(GatewayProperties properties, MqttTransport transport,
            Supplier<RuntimeSnapshot> snapshotSupplier, ObjectMapper objectMapper, Clock clock) {
        this.properties = properties;
        this.transport = transport;
        this.snapshotSupplier = snapshotSupplier;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.workers = Executors.newCachedThreadPool(daemonFactory());
    }

    /** 处理一条下行指令消息：非 cmd 消息忽略。 */
    public void handle(String topic, byte[] payload) {
        JsonNode root;
        try {
            root = objectMapper.readTree(payload);
        } catch (IOException ex) {
            log.warn("忽略无法解析的 MQTT 消息 topic={}：{}", topic, ex.getMessage());
            return;
        }
        if (!"cmd".equals(root.path("type").asText())) {
            return;
        }
        CmdCommand command;
        try {
            command = objectMapper.treeToValue(root.path("body"), CmdCommand.class);
        } catch (IOException | RuntimeException ex) {
            log.warn("指令格式非法：{}", ex.getMessage());
            return;
        }
        if (command.cmdId() == null || command.pointId() == null) {
            log.warn("指令缺少 cmdId/pointId，已忽略");
            return;
        }
        synchronized (results) {
            CmdAck previous = results.get(command.cmdId());
            if (previous != null) {
                publish(previous);
                return;
            }
        }
        if (!inFlight.add(command.cmdId())) {
            return;
        }
        workers.execute(() -> {
            try {
                execute(command);
            } catch (RuntimeException ex) {
                log.error("执行控制指令异常 cmdId={}", command.cmdId(), ex);
                fail(command, "COMM_FAIL", ex.getMessage());
            } finally {
                inFlight.remove(command.cmdId());
            }
        });
    }

    private void execute(CmdCommand command) {
        if (command.expireAt() != null && clock.millis() > command.expireAt()) {
            fail(command, "EXPIRED", "指令已超过 expireAt，拒绝执行");
            return;
        }
        RuntimeSnapshot snapshot = snapshotSupplier.get();
        if (snapshot == null) {
            fail(command, "NOT_WRITABLE", "网关配置尚未生效");
            return;
        }
        PointRuntime point = snapshot.point(command.pointId());
        ChannelRuntime channel = snapshot.channelOf(command.pointId());
        if (point == null || channel == null) {
            fail(command, "NOT_WRITABLE", "点位不存在或不属于本网关");
            return;
        }
        GatewayConfig.PointConfig config = point.config();
        if (!config.writable()) {
            fail(command, "NOT_WRITABLE", "点位未开启可写");
            return;
        }
        String action = command.action() == null ? "WRITE" : command.action().toUpperCase(java.util.Locale.ROOT);
        boolean release = "RELEASE".equals(action);
        if (!release && !"WRITE".equals(action)) {
            fail(command, "UNSUPPORTED", "不支持的指令动作：" + command.action());
            return;
        }
        String protocol = channel.config().protocol();
        if (release && !PROTOCOL_BACNET.equals(protocol)) {
            fail(command, "UNSUPPORTED", "Modbus 不支持释放控制");
            return;
        }
        if (!release) {
            String problem = validateValue(config, command.value());
            if (problem != null) {
                fail(command, "OUT_OF_RANGE", problem);
                return;
            }
        }
        if (PROTOCOL_BACNET.equals(protocol)) {
            int priority = command.priority() == null ? 16 : command.priority();
            if (priority < 8 || priority > 16) {
                fail(command, "UNSUPPORTED",
                        "BACnet 写优先级必须在 8~16；1~7 预留给生命安全与设备保护，平台禁止使用");
                return;
            }
        }

        synchronized (pointLocks.computeIfAbsent(command.pointId(), key -> new Object())) {
            ack(CmdAck.received(command.cmdId()));
            if (properties.isDebug()) {
                log.info("[调试模式] 收到控制指令但不写现场设备：cmdId={} pointId={} action={} value={}",
                        command.cmdId(), command.pointId(), action, command.value());
                ack(CmdAck.written(command.cmdId()));
                complete(command, CmdAck.confirmed(command.cmdId(), toReadback(command.value())));
                return;
            }
            DriverPlugin driver = channel.driver();
            try {
                if (release) {
                    driver.release(config, command.priority());
                } else {
                    driver.write(config, command.value(), command.priority());
                }
            } catch (UnsupportedOperationException ex) {
                fail(command, "UNSUPPORTED", ex.getMessage());
                return;
            } catch (RuntimeException ex) {
                fail(command, deviceFailureCode(ex), ex.getMessage());
                return;
            }
            ack(CmdAck.written(command.cmdId()));
            if (release) {
                complete(command, CmdAck.confirmed(command.cmdId(), null));
                return;
            }
            confirmByReadback(command, channel, config);
        }
    }

    /** 回读确认：延迟后反复读取，直到偏差在容差内或超时。 */
    private void confirmByReadback(CmdCommand command, ChannelRuntime channel, GatewayConfig.PointConfig config) {
        CmdCommand.Readback readback = CmdCommand.Readback.orDefault(command.readback());
        if (!sleep(readback.delayMs())) {
            fail(command, "READBACK_TIMEOUT", "网关停止运行，回读被中断");
            return;
        }
        long deadline = clock.millis() + readback.timeoutMs();
        boolean receivedValue = false;
        Object last = null;
        while (!Thread.currentThread().isInterrupted()) {
            try {
                last = channel.read(config);
                receivedValue = receivedValue || last != null;
                if (matches(last, command.value(), readback.tolerance())) {
                    complete(command, CmdAck.confirmed(command.cmdId(), toReadback(last)));
                    return;
                }
            } catch (RuntimeException ex) {
                last = null;
            }
            long remaining = deadline - clock.millis();
            if (remaining <= 0) {
                break;
            }
            if (!sleep(Math.min(200L, remaining))) {
                break;
            }
        }
        fail(command, receivedValue ? "READBACK_MISMATCH" : "READBACK_TIMEOUT",
                receivedValue ? "回读值与目标值偏差超出容差" : "回读超时，未读到点位值");
    }

    /** 网关本地纵深校验（mqtt-protocol 7.1 第 3 条）：类型与取值范围。 */
    private static String validateValue(GatewayConfig.PointConfig config, Object value) {
        if (value == null) {
            return "WRITE 指令缺少目标值";
        }
        String valueType = config.valueType() == null ? "ANALOG" : config.valueType();
        boolean digital = "DIGITAL".equals(valueType) || "ENUM".equals(valueType);
        if (digital) {
            if (!(value instanceof Boolean) && !(value instanceof Number)) {
                return "目标值必须是开关量或枚举值";
            }
        } else if (!(value instanceof Number)) {
            return "目标值必须是数值";
        }
        Double numeric = number(value);
        if (numeric == null) {
            return null;
        }
        if (config.validMin() != null && numeric < config.validMin()) {
            return "目标值低于点位下限 " + config.validMin();
        }
        if (config.validMax() != null && numeric > config.validMax()) {
            return "目标值高于点位上限 " + config.validMax();
        }
        return null;
    }

    private static boolean matches(Object readback, Object target, double tolerance) {
        if (readback == null || target == null) {
            return false;
        }
        if (target instanceof Boolean expected) {
            Double actual = number(readback);
            if (actual == null) {
                return false;
            }
            return expected == (actual != 0D);
        }
        Double expected = number(target);
        Double actual = number(readback);
        return expected != null && actual != null && Math.abs(expected - actual) <= Math.max(0D, tolerance);
    }

    private static String deviceFailureCode(RuntimeException ex) {
        String message = ex.getMessage() == null ? "" : ex.getMessage().toLowerCase(java.util.Locale.ROOT);
        if (message.contains("access") || message.contains("拒绝") || message.contains("denied")) {
            return "DEVICE_REJECT";
        }
        return "COMM_FAIL";
    }

    private void complete(CmdCommand command, CmdAck ack) {
        synchronized (results) {
            results.put(command.cmdId(), ack);
        }
        ack(ack);
    }

    private void fail(CmdCommand command, String code, String message) {
        complete(command, CmdAck.failed(command.cmdId(), code, message));
    }

    private void ack(CmdAck ack) {
        publish(ack);
    }

    private void publish(CmdAck ack) {
        if (!transport.isConnected()) {
            log.warn("MQTT 未连接，指令回执发送失败 cmdId={} stage={}", ack.cmdId(), ack.stage());
            return;
        }
        try {
            byte[] payload = objectMapper.writeValueAsBytes(
                    Envelope.of(Ulid.next(), clock.millis(), "cmdAck", ack));
            transport.publish(properties.topicPrefix() + "/cmd/ack", payload, false, noop());
        } catch (IOException ex) {
            log.warn("指令回执序列化失败 cmdId={}：{}", ack.cmdId(), ex.getMessage());
        }
    }

    private static boolean sleep(long millis) {
        if (millis <= 0L) {
            return true;
        }
        try {
            Thread.sleep(millis);
            return true;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static Double toReadback(Object value) {
        if (value instanceof Boolean flag) {
            return flag ? 1D : 0D;
        }
        return number(value);
    }

    private static Double number(Object value) {
        return value instanceof Number number ? number.doubleValue() : null;
    }

    private static MqttTransport.PublishCallback noop() {
        return new MqttTransport.PublishCallback() {
            @Override
            public void completed() {
            }

            @Override
            public void failed(Throwable cause) {
                log.debug("发布指令回执失败：{}", cause == null ? "unknown" : cause.getMessage());
            }
        };
    }

    private static ThreadFactory daemonFactory() {
        return runnable -> {
            Thread thread = new Thread(runnable, "gateway-cmd");
            thread.setDaemon(true);
            return thread;
        };
    }

    @Override
    public void close() {
        workers.shutdownNow();
    }
}
