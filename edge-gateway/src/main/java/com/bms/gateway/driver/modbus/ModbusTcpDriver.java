package com.bms.gateway.driver.modbus;

import com.bms.gateway.driver.DriverPlugin;
import com.bms.gateway.driver.ValueTransforms;
import com.bms.gateway.model.ChannelHealth;
import com.bms.gateway.model.GatewayConfig;
import com.bms.gateway.model.PointSample;
import com.bms.gateway.model.Quality;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Modbus TCP 驱动：按寄存器地址合并读取（FC1/2 最多 2000 位、FC3/4 最多 125 个寄存器），
 * 支持全部数据类型与 ABCD/CDAB/BADC/DCBA 字节序；写入支持 FC5/6/16。
 */
public final class ModbusTcpDriver implements DriverPlugin {

    private static final int DEFAULT_PORT = 502;

    private static final int DEFAULT_TIMEOUT_MS = 3000;

    private static final int DEFAULT_GAP = 8;

    private static final Set<String> DATA_TYPES = Set.of("int16", "uint16", "int32", "uint32",
            "float32", "float64", "bit");

    private final Map<Long, Slave> slaves = new HashMap<>();

    private final Map<Long, List<Task>> tasksByDevice = new HashMap<>();

    private final Map<Long, Task> taskByPoint = new HashMap<>();

    private final Map<Long, List<GatewayConfig.PointConfig>> invalidPoints = new HashMap<>();

    private List<Block> blocks = List.of();

    private volatile ChannelHealth health = ChannelHealth.ok(0, 0);

    private int maxRegisters = 125;

    private int maxBits = 2000;

    private int addressGap = DEFAULT_GAP;

    private int timeoutMillis = DEFAULT_TIMEOUT_MS;

    @Override
    public void open(GatewayConfig.ChannelConfig channel,
            List<GatewayConfig.FieldDeviceConfig> devices, List<GatewayConfig.PointConfig> points) {
        close();
        Map<String, Object> params = channel.params() == null ? Map.of() : channel.params();
        String channelHost = string(params.get("host"), "127.0.0.1");
        int channelPort = integer(params.get("port"), DEFAULT_PORT);
        timeoutMillis = integer(params.get("timeoutMs"), DEFAULT_TIMEOUT_MS);
        maxRegisters = Math.min(125, Math.max(1, integer(params.get("maxRegistersPerRead"), 125)));
        maxBits = Math.min(2000, Math.max(1, integer(params.get("maxBitsPerRead"), 2000)));
        addressGap = Math.max(0, integer(params.get("addressGap"), DEFAULT_GAP));

        for (GatewayConfig.FieldDeviceConfig device : devices) {
            Map<String, Object> address = device.address() == null ? Map.of() : device.address();
            String host = string(address.get("host"), channelHost);
            int port = integer(address.get("port"), channelPort);
            int slaveId = integer(address.get("slaveId"), 1);
            slaves.put(device.id(), new Slave(device.id(), host, port, slaveId));
        }
        for (GatewayConfig.PointConfig point : points) {
            Task task = task(point);
            if (task == null) {
                invalidPoints.computeIfAbsent(point.fieldDeviceId(), key -> new ArrayList<>()).add(point);
            } else {
                tasksByDevice.computeIfAbsent(point.fieldDeviceId(), key -> new ArrayList<>()).add(task);
                taskByPoint.put(point.id(), task);
            }
        }
        blocks = buildBlocks();
        health = ChannelHealth.ok(0, slaves.size());
    }

    private Task task(GatewayConfig.PointConfig point) {
        Map<String, Object> address = point.address() == null ? Map.of() : point.address();
        Object dataType = address.get("dataType");
        if (!(dataType instanceof String type) || !DATA_TYPES.contains(type)) {
            return null;
        }
        int function = integer(address.get("functionCode"), ModbusCodec.FC_READ_HOLDING);
        int start = integer(address.get("registerAddress"), -1);
        if (start < 0 || start > 65535) {
            return null;
        }
        int quantity = ModbusCodec.registerCount(type);
        if (function == ModbusCodec.FC_READ_COILS || function == ModbusCodec.FC_READ_DISCRETE) {
            if (!"bit".equals(type)) {
                return null;
            }
            quantity = 1;
        } else if (function != ModbusCodec.FC_READ_HOLDING && function != ModbusCodec.FC_READ_INPUT) {
            return null;
        }
        return new Task(point, function, start, quantity);
    }

    private List<Block> buildBlocks() {
        List<Block> result = new ArrayList<>();
        for (Map.Entry<Long, List<Task>> entry : tasksByDevice.entrySet()) {
            Map<Integer, List<Task>> byFunction = new HashMap<>();
            for (Task task : entry.getValue()) {
                byFunction.computeIfAbsent(task.function(), key -> new ArrayList<>()).add(task);
            }
            for (Map.Entry<Integer, List<Task>> group : byFunction.entrySet()) {
                List<Task> sorted = new ArrayList<>(group.getValue());
                sorted.sort(Comparator.comparingInt(Task::start));
                int limit = isBitFunction(group.getKey()) ? maxBits : maxRegisters;
                int index = 0;
                while (index < sorted.size()) {
                    Task first = sorted.get(index);
                    int start = first.start();
                    int end = first.end();
                    List<Task> members = new ArrayList<>();
                    members.add(first);
                    index++;
                    while (index < sorted.size()) {
                        Task next = sorted.get(index);
                        int nextEnd = Math.max(end, next.end());
                        if (next.start() > end + addressGap || nextEnd - start > limit) {
                            break;
                        }
                        members.add(next);
                        end = nextEnd;
                        index++;
                    }
                    result.add(new Block(entry.getKey(), group.getKey(), start, end - start, members));
                }
            }
        }
        return result;
    }

    private List<Block> blocksOf(long deviceId) {
        return blocks.stream().filter(block -> block.deviceId() == deviceId).toList();
    }

    @Override
    public List<PointSample> poll() {
        long started = System.nanoTime();
        long timestamp = System.currentTimeMillis();
        List<PointSample> samples = new ArrayList<>();
        int devicesOk = 0;
        int devicesFail = 0;
        boolean degraded = false;

        for (Slave slave : slaves.values()) {
            List<Task> tasks = tasksByDevice.getOrDefault(slave.deviceId(), List.of());
            for (GatewayConfig.PointConfig invalid : invalidPoints.getOrDefault(slave.deviceId(),
                    List.of())) {
                samples.add(new PointSample(invalid.id(), timestamp, null, Quality.CONFIG_ERROR));
                degraded = true;
            }
            if (tasks.isEmpty()) {
                continue;
            }
            try {
                ensureConnected(slave);
                Map<Long, Object> values = new HashMap<>();
                int blockFailures = 0;
                int blockTotal = 0;
                for (Block block : blocksOf(slave.deviceId())) {
                    blockTotal++;
                    int[] registers;
                    boolean[] bits;
                    try {
                        byte[] pdu = request(slave,
                                ModbusCodec.readRequest(slave.nextTransaction(), slave.unitId(),
                                        block.function(), block.start(), block.quantity()),
                                block.function());
                        registers = isBitFunction(block.function())
                                ? new int[0]
                                : ModbusCodec.decodeRegisters(pdu);
                        bits = isBitFunction(block.function())
                                ? ModbusCodec.decodeBits(pdu, block.quantity())
                                : new boolean[0];
                    } catch (RuntimeException ex) {
                        blockFailures++;
                        for (Task task : block.tasks()) {
                            values.put(task.point().id(), null);
                        }
                        continue;
                    }
                    for (Task task : block.tasks()) {
                        values.put(task.point().id(),
                                decode(task, block, registers, bits));
                    }
                }
                if (blockTotal > 0 && blockFailures == blockTotal) {
                    devicesFail++;
                    degraded = true;
                    for (Task task : tasks) {
                        samples.add(new PointSample(task.point().id(), timestamp, null,
                                Quality.COMM_FAIL));
                    }
                    continue;
                }
                devicesOk++;
                if (blockFailures > 0) {
                    degraded = true;
                }
                for (Task task : tasks) {
                    Object value = values.get(task.point().id());
                    if (value == null) {
                        samples.add(new PointSample(task.point().id(), timestamp, null,
                                Quality.COMM_FAIL));
                    } else {
                        samples.add(new PointSample(task.point().id(), timestamp,
                                ValueTransforms.apply(value, task.point().transform()), Quality.GOOD));
                    }
                }
            } catch (RuntimeException ex) {
                devicesFail++;
                degraded = true;
                for (Task task : tasks) {
                    samples.add(new PointSample(task.point().id(), timestamp, null, Quality.COMM_FAIL));
                }
            }
        }
        long elapsedMs = (System.nanoTime() - started) / 1_000_000L;
        String state = devicesFail == 0 && !degraded ? ChannelHealth.OK
                : (devicesOk == 0 && devicesFail > 0 ? ChannelHealth.FAILED : ChannelHealth.DEGRADED);
        health = new ChannelHealth(state, devicesOk, devicesFail, elapsedMs);
        return samples;
    }

    private static Object decode(Task task, Block block, int[] registers, boolean[] bits) {
        Map<String, Object> address = task.point().address();
        Object dataType = address.get("dataType");
        if (isBitFunction(block.function())) {
            return bits[task.start() - block.start()] ? 1 : 0;
        }
        int offset = task.start() - block.start();
        if (offset + task.quantity() > registers.length) {
            return null;
        }
        int[] slice = new int[task.quantity()];
        System.arraycopy(registers, offset, slice, 0, slice.length);
        Integer bitIndex = number(address.get("bitIndex"));
        return ModbusCodec.decodeValue(slice, String.valueOf(dataType),
                (String) address.get("byteOrder"), bitIndex);
    }

    @Override
    public void write(GatewayConfig.PointConfig point, Object value, Integer priority) {
        Slave slave = slaves.get(point.fieldDeviceId());
        if (slave == null) {
            throw new IllegalArgumentException("点位所属通信设备不存在：" + point.id());
        }
        Map<String, Object> address = point.address() == null ? Map.of() : point.address();
        int function = integer(address.get("functionCode"), ModbusCodec.FC_READ_HOLDING);
        int register = integer(address.get("registerAddress"), -1);
        String dataType = String.valueOf(address.get("dataType"));
        String byteOrder = (String) address.get("byteOrder");
        if (register < 0) {
            throw new IllegalArgumentException("缺少 registerAddress");
        }
        if (function == ModbusCodec.FC_READ_DISCRETE || function == ModbusCodec.FC_READ_INPUT) {
            throw new UnsupportedOperationException("功能码 " + function + " 为只读");
        }
        if (function == ModbusCodec.FC_READ_COILS) {
            request(slave, ModbusCodec.writeSingleCoil(slave.nextTransaction(), slave.unitId(),
                    register, truthy(value)), ModbusCodec.FC_WRITE_COIL);
            return;
        }
        if ("bit".equals(dataType)) {
            Integer bitIndex = number(address.get("bitIndex"));
            if (bitIndex == null) {
                throw new IllegalArgumentException("dataType=bit 时必须提供 bitIndex");
            }
            int[] current = readRegisters(slave, register, 1);
            int updated = truthy(value) ? current[0] | (1 << bitIndex)
                    : current[0] & ~(1 << bitIndex);
            request(slave, ModbusCodec.writeSingleRegister(slave.nextTransaction(), slave.unitId(),
                    register, updated), ModbusCodec.FC_WRITE_REGISTER);
            return;
        }
        int[] registers = ModbusCodec.encodeValue(value, dataType, byteOrder);
        if (registers.length == 1) {
            request(slave, ModbusCodec.writeSingleRegister(slave.nextTransaction(), slave.unitId(),
                    register, registers[0]), ModbusCodec.FC_WRITE_REGISTER);
        } else {
            request(slave, ModbusCodec.writeMultipleRegisters(slave.nextTransaction(),
                    slave.unitId(), register, registers), ModbusCodec.FC_WRITE_REGISTERS);
        }
    }

    @Override
    public Object read(GatewayConfig.PointConfig point) {
        Task task = taskByPoint.get(point.id());
        if (task == null) {
            throw new IllegalArgumentException("点位地址非法：" + point.id());
        }
        Slave slave = slaves.get(task.point().fieldDeviceId());
        if (slave == null) {
            throw new IllegalArgumentException("点位所属通信设备不存在：" + point.id());
        }
        byte[] pdu = request(slave, ModbusCodec.readRequest(slave.nextTransaction(), slave.unitId(),
                task.function(), task.start(), task.quantity()), task.function());
        if (isBitFunction(task.function())) {
            boolean[] bits = ModbusCodec.decodeBits(pdu, task.quantity());
            return bits.length > 0 && bits[0] ? 1 : 0;
        }
        int[] registers = ModbusCodec.decodeRegisters(pdu);
        Block block = new Block(slave.deviceId(), task.function(), task.start(), task.quantity(), List.of(task));
        return decode(task, block, registers, new boolean[0]);
    }

    private int[] readRegisters(Slave slave, int address, int quantity) {
        byte[] pdu = request(slave, ModbusCodec.readRequest(slave.nextTransaction(), slave.unitId(),
                ModbusCodec.FC_READ_HOLDING, address, quantity), ModbusCodec.FC_READ_HOLDING);
        return ModbusCodec.decodeRegisters(pdu);
    }

    @Override
    public void release(GatewayConfig.PointConfig point, Integer priority) {
        throw new UnsupportedOperationException("Modbus 不支持优先级与释放控制");
    }

    @Override
    public ChannelHealth health() {
        return health;
    }

    @Override
    public void close() {
        slaves.values().forEach(Slave::close);
        slaves.clear();
        tasksByDevice.clear();
        taskByPoint.clear();
        invalidPoints.clear();
        blocks = List.of();
    }

    private void ensureConnected(Slave slave) {
        if (slave.socket != null && slave.socket.isConnected() && !slave.socket.isClosed()) {
            return;
        }
        slave.close();
        try {
            Socket socket = new Socket();
            socket.connect(new InetSocketAddress(slave.host, slave.port), timeoutMillis);
            socket.setSoTimeout(timeoutMillis);
            socket.setTcpNoDelay(true);
            slave.socket = socket;
            slave.input = socket.getInputStream();
            slave.output = socket.getOutputStream();
        } catch (IOException ex) {
            throw new ModbusException("连接 " + slave.host + ":" + slave.port + " 失败：" + ex.getMessage());
        }
    }

    private byte[] request(Slave slave, byte[] frame, int function) {
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                ensureConnected(slave);
                slave.output.write(frame);
                slave.output.flush();
                byte[] header = readFully(slave.input, 7);
                int protocol = ((header[2] & 0xFF) << 8) | (header[3] & 0xFF);
                int length = ((header[4] & 0xFF) << 8) | (header[5] & 0xFF);
                if (protocol != 0 || length < 2) {
                    throw new ModbusException("MBAP 报文非法");
                }
                byte[] pdu = readFully(slave.input, length - 1);
                int responseFunction = pdu[0] & 0xFF;
                if (responseFunction == (function | 0x80)) {
                    throw new ModbusException("Modbus 异常响应，异常码 " + (pdu[1] & 0xFF));
                }
                if (responseFunction != function) {
                    throw new ModbusException("响应功能码不匹配：" + responseFunction);
                }
                return pdu;
            } catch (IOException | ModbusException ex) {
                slave.close();
                if (attempt == 1) {
                    throw new ModbusException("Modbus 请求失败：" + ex.getMessage());
                }
            }
        }
        throw new ModbusException("Modbus 请求失败");
    }

    private static byte[] readFully(InputStream input, int length) throws IOException {
        byte[] buffer = input.readNBytes(length);
        if (buffer.length < length) {
            throw new EOFException("Modbus 响应不完整");
        }
        return buffer;
    }

    private static boolean isBitFunction(int function) {
        return function == ModbusCodec.FC_READ_COILS || function == ModbusCodec.FC_READ_DISCRETE;
    }

    private static boolean truthy(Object value) {
        return Boolean.TRUE.equals(value) || (value instanceof Number number && number.doubleValue() != 0);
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

    private static final class Slave {

        private final long deviceId;

        private final String host;

        private final int port;

        private final int unitId;

        private Socket socket;

        private InputStream input;

        private OutputStream output;

        private int transaction;

        Slave(long deviceId, String host, int port, int unitId) {
            this.deviceId = deviceId;
            this.host = host;
            this.port = port;
            this.unitId = unitId;
        }

        long deviceId() {
            return deviceId;
        }

        int unitId() {
            return unitId;
        }

        synchronized int nextTransaction() {
            transaction = (transaction + 1) & 0xFFFF;
            return transaction;
        }

        void close() {
            if (socket != null) {
                try {
                    socket.close();
                } catch (IOException ignored) {
                    // 关闭失败不影响重连
                }
            }
            socket = null;
            input = null;
            output = null;
        }
    }

    private record Task(GatewayConfig.PointConfig point, int function, int start, int quantity) {

        int end() {
            return start + quantity;
        }
    }

    private record Block(long deviceId, int function, int start, int quantity, List<Task> tasks) {
    }

    /** Modbus 通讯异常（内部用于重试与质量码映射）。 */
    public static final class ModbusException extends RuntimeException {

        public ModbusException(String message) {
            super(message);
        }
    }
}
