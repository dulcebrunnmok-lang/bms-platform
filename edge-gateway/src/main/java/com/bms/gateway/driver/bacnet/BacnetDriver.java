package com.bms.gateway.driver.bacnet;

import com.bms.gateway.driver.DriverPlugin;
import com.bms.gateway.driver.ValueTransforms;
import com.bms.gateway.model.ChannelHealth;
import com.bms.gateway.model.GatewayConfig;
import com.bms.gateway.model.PointSample;
import com.bms.gateway.model.Quality;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * BACnet/IP 驱动：ReadPropertyMultiple 批量读（按对象聚合属性）、COV 订阅（失败自动退回轮询）、
 * WriteProperty（优先级 8~16，RELEASE 写 NULL）、Who-Is 发现。
 */
public final class BacnetDriver implements DriverPlugin {

    private static final int DEFAULT_PORT = 47808;

    private static final int DEFAULT_TIMEOUT_MS = 3000;

    private static final int DEFAULT_RETRIES = 2;

    private static final long DEFAULT_COV_TIMEOUT_MS = 300_000;

    private final Map<Long, DeviceState> devices = new LinkedHashMap<>();

    private final Map<Long, PointState> pointStates = new HashMap<>();

    private final List<GatewayConfig.PointConfig> invalidPoints = new ArrayList<>();

    private DatagramSocket socket;

    private int timeoutMillis = DEFAULT_TIMEOUT_MS;

    private int retries = DEFAULT_RETRIES;

    private int maxPropertiesPerRead = 20;

    private long covTimeoutMillis = DEFAULT_COV_TIMEOUT_MS;

    private int invokeId;

    private volatile ChannelHealth health = ChannelHealth.ok(0, 0);

    @Override
    public void open(GatewayConfig.ChannelConfig channel,
            List<GatewayConfig.FieldDeviceConfig> fieldDevices,
            List<GatewayConfig.PointConfig> points) {
        close();
        Map<String, Object> params = channel.params() == null ? Map.of() : channel.params();
        String channelHost = string(params.get("host"), "127.0.0.1");
        int channelPort = integer(params.get("port"), DEFAULT_PORT);
        timeoutMillis = integer(params.get("timeoutMs"), DEFAULT_TIMEOUT_MS);
        retries = integer(params.get("retries"), DEFAULT_RETRIES);
        maxPropertiesPerRead = Math.max(1, Math.min(50,
                integer(params.get("maxPropertiesPerRead"), 20)));
        covTimeoutMillis = integer(params.get("covTimeoutMs"), (int) DEFAULT_COV_TIMEOUT_MS);
        try {
            socket = new DatagramSocket(integer(params.get("localPort"), 0));
            socket.setSoTimeout(timeoutMillis);
        } catch (IOException ex) {
            throw new IllegalStateException("无法创建 BACnet UDP 套接字", ex);
        }
        Map<Long, GatewayConfig.FieldDeviceConfig> deviceById = new HashMap<>();
        for (GatewayConfig.FieldDeviceConfig device : fieldDevices) {
            deviceById.put(device.id(), device);
            String host = channelHost;
            int port = channelPort;
            Map<String, Object> address = device.address() == null ? Map.of() : device.address();
            if (address.get("networkAddress") instanceof String network && !network.isBlank()) {
                int colon = network.lastIndexOf(':');
                host = colon > 0 ? network.substring(0, colon) : network;
                port = colon > 0 ? Integer.parseInt(network.substring(colon + 1)) : channelPort;
            }
            int instance = integer(address.get("deviceInstance"), 0);
            try {
                devices.put(device.id(), new DeviceState(device.id(), InetAddress.getByName(host),
                        port, instance));
            } catch (IOException ex) {
                devices.put(device.id(), new DeviceState(device.id(), null, port, instance));
            }
        }
        for (GatewayConfig.PointConfig point : points) {
            PointState state = pointState(point, deviceById);
            if (state == null) {
                invalidPoints.add(point);
            } else {
                pointStates.put(point.id(), state);
                DeviceState device = devices.get(point.fieldDeviceId());
                if (device != null) {
                    device.points.add(state);
                }
            }
        }
        readInitialValues();
        subscribeCovPoints();
        health = ChannelHealth.ok(0, devices.size());
    }

    private PointState pointState(GatewayConfig.PointConfig point,
            Map<Long, GatewayConfig.FieldDeviceConfig> deviceById) {
        if (!deviceById.containsKey(point.fieldDeviceId())) {
            return null;
        }
        Map<String, Object> address = point.address() == null ? Map.of() : point.address();
        Integer objectType = address.get("objectType") instanceof String name
                ? BacnetCodec.objectType(name) : null;
        Integer propertyId = address.get("property") instanceof String name
                ? BacnetCodec.propertyId(name) : Integer.valueOf(BacnetCodec.PROP_PRESENT_VALUE);
        Integer instance = number(address.get("objectInstance"));
        if (objectType == null || instance == null || propertyId == null) {
            return null;
        }
        boolean cov = "COV".equals(point.acquireMode());
        return new PointState(point, objectType, instance, propertyId,
                number(address.get("arrayIndex")), cov);
    }

    /** 读取初值，避免 COV 点位在首个通知前没有数据；失败不影响配置生效。 */
    private void readInitialValues() {
        for (DeviceState device : devices.values()) {
            if (device.address == null || device.points.isEmpty()) {
                continue;
            }
            try {
                readDevice(device, new ArrayList<>(device.points));
                long now = System.currentTimeMillis();
                for (PointState state : device.points) {
                    if (state.cov && state.lastValue != null) {
                        state.covValue = state.lastValue;
                        state.covAt = now;
                    }
                }
            } catch (RuntimeException ignored) {
                // 设备离线时保留配置，轮询继续重试
            }
        }
    }

    private void subscribeCovPoints() {
        for (DeviceState device : devices.values()) {
            Map<String, List<PointState>> groups = new LinkedHashMap<>();
            for (PointState state : device.points) {
                if (!state.cov) {
                    continue;
                }
                groups.computeIfAbsent(state.objectType + ":" + state.instance, key -> new ArrayList<>())
                        .add(state);
            }
            for (List<PointState> group : groups.values()) {
                PointState first = group.get(0);
                try {
                    transact(device, BacnetCodec.subscribeCov(nextInvokeId(), 1, first.objectType,
                            first.instance, 3600));
                    group.forEach(state -> state.covSubscribed = true);
                } catch (RuntimeException ex) {
                    // COV 不可用时退回轮询
                }
            }
        }
    }

    @Override
    public List<PointSample> poll() {
        long started = System.nanoTime();
        long now = System.currentTimeMillis();
        drainNotifications();
        List<PointSample> samples = new ArrayList<>();
        int devicesOk = 0;
        int devicesFail = 0;
        boolean degraded = false;
        for (GatewayConfig.PointConfig invalid : invalidPoints) {
            samples.add(new PointSample(invalid.id(), now, null, Quality.CONFIG_ERROR));
            degraded = true;
        }
        for (DeviceState device : devices.values()) {
            if (device.points.isEmpty()) {
                continue;
            }
            if (device.address == null) {
                devicesFail++;
                degraded = true;
                addFailure(samples, device.points, now);
                continue;
            }
            List<PointState> toPoll = new ArrayList<>();
            for (PointState state : device.points) {
                if (state.covSubscribed && state.covValue != null
                        && now - state.covAt <= covTimeoutMillis) {
                    samples.add(sample(state, state.covValue, state.covAt));
                } else {
                    toPoll.add(state);
                }
            }
            boolean deviceOk = true;
            for (List<PointState> chunk : chunks(toPoll, maxPropertiesPerRead)) {
                try {
                    readDevice(device, chunk);
                    for (PointState state : chunk) {
                        if (state.lastValue == null) {
                            samples.add(new PointSample(state.point.id(), now, null,
                                    Quality.CONFIG_ERROR));
                            degraded = true;
                        } else {
                            samples.add(sample(state, state.lastValue, now));
                        }
                    }
                } catch (RuntimeException ex) {
                    deviceOk = false;
                    degraded = true;
                    addFailure(samples, chunk, now);
                }
            }
            if (deviceOk) {
                devicesOk++;
            } else {
                devicesFail++;
            }
        }
        long elapsedMs = (System.nanoTime() - started) / 1_000_000L;
        String state = devicesFail == 0 && !degraded ? ChannelHealth.OK
                : devicesOk == 0 && devicesFail > 0 ? ChannelHealth.FAILED : ChannelHealth.DEGRADED;
        health = new ChannelHealth(state, devicesOk, devicesFail, elapsedMs);
        return samples;
    }

    private static void addFailure(List<PointSample> samples, List<PointState> states, long now) {
        for (PointState state : states) {
            samples.add(new PointSample(state.point.id(), now, null, Quality.COMM_FAIL));
        }
    }

    private static PointSample sample(PointState state, Object value, long timestamp) {
        return new PointSample(state.point.id(), timestamp,
                ValueTransforms.apply(value, state.point.transform()), Quality.GOOD);
    }

    private static List<List<PointState>> chunks(List<PointState> states, int size) {
        List<List<PointState>> result = new ArrayList<>();
        for (int index = 0; index < states.size(); index += size) {
            result.add(states.subList(index, Math.min(states.size(), index + size)));
        }
        return result;
    }

    /** 按对象聚合属性并发起 RPM；结果写入 {@link PointState#lastValue}。 */
    private void readDevice(DeviceState device, List<PointState> states) {
        Map<String, List<PointState>> byObject = new LinkedHashMap<>();
        for (PointState state : states) {
            byObject.computeIfAbsent(state.objectType + ":" + state.instance,
                    key -> new ArrayList<>()).add(state);
        }
        for (List<PointState> group : byObject.values()) {
            PointState first = group.get(0);
            List<BacnetCodec.PropertyRef> refs = new ArrayList<>();
            for (PointState state : group) {
                refs.add(new BacnetCodec.PropertyRef(state.propertyId, state.arrayIndex));
            }
            byte[] response = transact(device,
                    BacnetCodec.readPropertyMultiple(nextInvokeId(), first.objectType, first.instance,
                            refs));
            String error = BacnetCodec.errorText(response);
            if (error != null) {
                throw new BacnetException(error);
            }
            Map<Integer, Object> values = BacnetCodec.parseReadPropertyMultipleAck(response);
            for (PointState state : group) {
                state.lastValue = values.get(state.propertyId);
            }
        }
    }

    @Override
    public void write(GatewayConfig.PointConfig point, Object value, Integer priority) {
        write(point, value, priority, false);
    }

    @Override
    public Object read(GatewayConfig.PointConfig point) {
        PointState state = pointStates.get(point.id());
        if (state == null) {
            throw new IllegalArgumentException("点位地址非法：" + point.id());
        }
        DeviceState device = devices.get(point.fieldDeviceId());
        if (device == null || device.address == null) {
            throw new BacnetException("点位所属设备不可用：" + point.fieldDeviceId());
        }
        byte[] response = transact(device, BacnetCodec.readPropertyMultiple(nextInvokeId(), state.objectType,
                state.instance, List.of(new BacnetCodec.PropertyRef(state.propertyId, state.arrayIndex))));
        String error = BacnetCodec.errorText(response);
        if (error != null) {
            throw new BacnetException(error);
        }
        Map<Integer, Object> values = BacnetCodec.parseReadPropertyMultipleAck(response);
        return values.get(state.propertyId);
    }

    @Override
    public void release(GatewayConfig.PointConfig point, Integer priority) {
        write(point, null, priority, true);
    }

    private void write(GatewayConfig.PointConfig point, Object value, Integer priority,
            boolean release) {
        PointState state = pointStates.get(point.id());
        if (state == null) {
            throw new IllegalArgumentException("点位地址非法：" + point.id());
        }
        int effectivePriority = priority == null ? 16 : priority;
        if (effectivePriority < 8 || effectivePriority > 16) {
            throw new IllegalArgumentException("BACnet 写优先级必须介于 8 和 16 之间");
        }
        DeviceState device = devices.get(point.fieldDeviceId());
        if (device == null || device.address == null) {
            throw new BacnetException("点位所属设备不可用：" + point.fieldDeviceId());
        }
        byte[] response = transact(device, BacnetCodec.writeProperty(nextInvokeId(), state.objectType,
                state.instance, state.propertyId, release ? null : value, effectivePriority));
        String error = BacnetCodec.errorText(response);
        if (error != null) {
            throw new BacnetException(error);
        }
    }

    /** Who-Is 发现：向指定地址（或广播）发送 Who-Is，收集 I-Am。 */
    public List<Discovered> discover(String host, int port, Integer lowLimit, Integer highLimit) {
        List<Discovered> found = new ArrayList<>();
        try {
            InetAddress target = InetAddress.getByName(host);
            byte[] whoIs = BacnetCodec.frame(BacnetCodec.whoIs(lowLimit, highLimit));
            socket.send(new DatagramPacket(whoIs, whoIs.length, target, port));
            long deadline = System.currentTimeMillis() + timeoutMillis;
            while (System.currentTimeMillis() < deadline) {
                byte[] datagram = receive(Math.max(1, deadline - System.currentTimeMillis()));
                if (datagram == null) {
                    break;
                }
                byte[] apdu = BacnetCodec.apdu(datagram);
                if (apdu == null) {
                    continue;
                }
                Integer instance = BacnetCodec.parseIAm(apdu);
                if (instance != null) {
                    found.add(new Discovered(instance, host, port));
                }
            }
        } catch (IOException ex) {
            throw new BacnetException("Who-Is 发送失败：" + ex.getMessage());
        }
        return found;
    }

    private byte[] transact(DeviceState device, byte[] apdu) {
        int expectedInvoke = BacnetCodec.invokeId(apdu);
        byte[] datagram = BacnetCodec.frame(apdu);
        for (int attempt = 0; attempt <= retries; attempt++) {
            try {
                socket.send(new DatagramPacket(datagram, datagram.length, device.address, device.port));
                long deadline = System.currentTimeMillis() + timeoutMillis;
                while (System.currentTimeMillis() < deadline) {
                    byte[] received = receive(Math.max(1, deadline - System.currentTimeMillis()));
                    if (received == null) {
                        break;
                    }
                    byte[] response = BacnetCodec.apdu(received);
                    if (response == null) {
                        continue;
                    }
                    int type = BacnetCodec.pduType(response);
                    if (type == 1) {
                        handleUnconfirmed(response);
                        continue;
                    }
                    if ((type == 2 || type == 5) && BacnetCodec.invokeId(response) == expectedInvoke) {
                        return response;
                    }
                }
            } catch (IOException ex) {
                throw new BacnetException("BACnet 通讯失败：" + ex.getMessage());
            }
        }
        throw new BacnetException("BACnet 请求超时（invokeId=" + expectedInvoke + "）");
    }

    /** 处理 socket 中已到达的 COV 通知（不阻塞采集）。 */
    private void drainNotifications() {
        if (socket == null) {
            return;
        }
        try {
            while (true) {
                byte[] received = receive(1);
                if (received == null) {
                    return;
                }
                byte[] apdu = BacnetCodec.apdu(received);
                if (apdu != null && BacnetCodec.pduType(apdu) == 1) {
                    handleUnconfirmed(apdu);
                }
            }
        } catch (IOException ignored) {
            // 非致命：下一轮继续
        }
    }

    private void handleUnconfirmed(byte[] apdu) {
        if (BacnetCodec.service(apdu) != BacnetCodec.SERVICE_UNCONFIRMED_COV) {
            return;
        }
        BacnetCodec.CovEvent event = BacnetCodec.parseCovNotification(apdu);
        if (event == null) {
            return;
        }
        for (PointState state : pointStates.values()) {
            if (state.objectType == event.objectType() && state.instance == event.instance()
                    && state.propertyId == event.propertyId()) {
                state.covValue = event.value();
                state.covAt = System.currentTimeMillis();
            }
        }
    }

    private byte[] receive(long timeoutMillisValue) throws IOException {
        byte[] buffer = new byte[1500];
        DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
        try {
            socket.setSoTimeout((int) Math.min(Integer.MAX_VALUE, Math.max(1, timeoutMillisValue)));
            socket.receive(packet);
        } catch (SocketTimeoutException ex) {
            return null;
        }
        byte[] data = new byte[packet.getLength()];
        System.arraycopy(packet.getData(), packet.getOffset(), data, 0, packet.getLength());
        return data;
    }

    private synchronized int nextInvokeId() {
        invokeId = (invokeId + 1) & 0xFF;
        return invokeId;
    }

    @Override
    public ChannelHealth health() {
        return health;
    }

    @Override
    public void close() {
        if (socket != null) {
            socket.close();
            socket = null;
        }
        devices.clear();
        pointStates.clear();
        invalidPoints.clear();
    }

    private static String string(Object value, String fallback) {
        return value == null ? fallback : String.valueOf(value);
    }

    private static int integer(Object value, int fallback) {
        return value instanceof Number number ? number.intValue() : fallback;
    }

    private static Integer number(Object value) {
        return value instanceof Number number ? number.intValue() : null;
    }

    private static final class DeviceState {

        private final long deviceId;

        private final InetAddress address;

        private final int port;

        private final int deviceInstance;

        private final List<PointState> points = new ArrayList<>();

        DeviceState(long deviceId, InetAddress address, int port, int deviceInstance) {
            this.deviceId = deviceId;
            this.address = address;
            this.port = port;
            this.deviceInstance = deviceInstance;
        }
    }

    private static final class PointState {

        private final GatewayConfig.PointConfig point;

        private final int objectType;

        private final int instance;

        private final int propertyId;

        private final Integer arrayIndex;

        private final boolean cov;

        private boolean covSubscribed;

        private Object covValue;

        private long covAt;

        private Object lastValue;

        PointState(GatewayConfig.PointConfig point, int objectType, int instance, int propertyId,
                Integer arrayIndex, boolean cov) {
            this.point = point;
            this.objectType = objectType;
            this.instance = instance;
            this.propertyId = propertyId;
            this.arrayIndex = arrayIndex;
            this.cov = cov;
        }
    }

    public record Discovered(int deviceInstance, String host, int port) {
    }

    /** BACnet 通讯/协议异常。 */
    public static final class BacnetException extends RuntimeException {

        public BacnetException(String message) {
            super(message);
        }
    }
}
