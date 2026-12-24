package com.bms.gateway.driver.bacnet;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 测试用 BACnet/IP 服务端：RPM、ReadProperty、WriteProperty、SubscribeCOV（立即推送通知）、Who-Is。
 */
final class BacnetTestServer implements AutoCloseable {

    private final DatagramSocket socket;

    private final Thread thread;

    private final Map<String, SimObject> objects = new ConcurrentHashMap<>();

    private final List<Write> writes = new CopyOnWriteArrayList<>();

    private final AtomicInteger rpmRequests = new AtomicInteger();

    private final AtomicInteger subscriptions = new AtomicInteger();

    private volatile float covValue = 30.5f;

    private volatile boolean running = true;

    BacnetTestServer() throws IOException {
        socket = new DatagramSocket(0, InetAddress.getByName("127.0.0.1"));
        socket.setSoTimeout(200);
        objects.put("0:1", new SimObject(0, 1, 21.5f, 0));
        objects.put("1:2", new SimObject(1, 2, 10.0f, 0));
        objects.put("3:3", new SimObject(3, 3, 0f, 1));
        objects.put("19:4", new SimObject(19, 4, 0f, 2));
        thread = new Thread(this::serve, "bacnet-test-server");
        thread.setDaemon(true);
        thread.start();
    }

    int port() {
        return socket.getLocalPort();
    }

    int rpmRequests() {
        return rpmRequests.get();
    }

    int subscriptions() {
        return subscriptions.get();
    }

    List<Write> writes() {
        return writes;
    }

    void setCovValue(float value) {
        this.covValue = value;
    }

    private void serve() {
        byte[] buffer = new byte[1500];
        while (running) {
            DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
            try {
                socket.receive(packet);
            } catch (SocketTimeoutException ex) {
                continue;
            } catch (IOException ex) {
                return;
            }
            handle(packet);
        }
    }

    private void handle(DatagramPacket packet) {
        try {
            byte[] apdu = BacnetCodec.apdu(packet.getData());
            if (apdu == null) {
                return;
            }
            if (BacnetCodec.pduType(apdu) == 1 && BacnetCodec.service(apdu) == BacnetCodec.SERVICE_WHO_IS) {
                send(packet, iAm(1001));
                return;
            }
            if (BacnetCodec.pduType(apdu) != 0) {
                return;
            }
            int invoke = BacnetCodec.invokeId(apdu);
            switch (BacnetCodec.service(apdu)) {
                case BacnetCodec.SERVICE_READ_PROPERTY_MULTIPLE -> send(packet,
                        readPropertyMultiple(apdu, invoke));
                case BacnetCodec.SERVICE_READ_PROPERTY -> send(packet, readProperty(apdu, invoke));
                case BacnetCodec.SERVICE_WRITE_PROPERTY -> send(packet, writeProperty(apdu, invoke));
                case BacnetCodec.SERVICE_SUBSCRIBE_COV -> {
                    subscribeCov(apdu, packet);
                }
                default -> {
                    // 不支持的服务：忽略
                }
            }
        } catch (RuntimeException | IOException ignored) {
            // 测试服务端忽略坏包
        }
    }

    private void subscribeCov(byte[] apdu, DatagramPacket packet) throws IOException {
        subscriptions.incrementAndGet();
        int objectId = intAt(apdu, 7);
        send(packet, complexAck(BacnetCodec.invokeId(apdu), BacnetCodec.SERVICE_SUBSCRIBE_COV,
                new byte[0]));
        int type = (objectId >>> 22) & 0x3FF;
        int instance = objectId & 0x3FFFFF;
        byte[] payload = cat(BacnetCodec.context(0, new byte[] {1}),
                BacnetCodec.contextObjectId(1, type, instance),
                BacnetCodec.context(2, new byte[] {0}),
                BacnetCodec.opening(1),
                BacnetCodec.context(0, new byte[] {(byte) BacnetCodec.PROP_PRESENT_VALUE}),
                BacnetCodec.opening(2), BacnetCodec.appReal(covValue), BacnetCodec.closing(2),
                BacnetCodec.closing(1));
        send(packet, cat(new byte[] {0x10, 0x02}, payload));
    }

    private byte[] readPropertyMultiple(byte[] apdu, int invoke) {
        rpmRequests.incrementAndGet();
        int objectId = intAt(apdu, 5);
        int position = 9;
        position++;
        List<Integer> properties = new ArrayList<>();
        while ((apdu[position] & 0xFF) != 0x1F) {
            position++;
            properties.add(apdu[position++] & 0xFF);
            if ((apdu[position] & 0xFF) == 0x19) {
                position += 2;
            }
        }
        return complexAck(invoke, BacnetCodec.SERVICE_READ_PROPERTY_MULTIPLE,
                rpmPayload(objectId, properties));
    }

    private byte[] readProperty(byte[] apdu, int invoke) {
        int objectId = intAt(apdu, 5);
        int property = apdu[10] & 0xFF;
        SimObject object = object(objectId);
        byte[] payload = cat(BacnetCodec.contextObjectId(0, object.type, object.instance),
                BacnetCodec.context(1, new byte[] {(byte) property}),
                BacnetCodec.opening(3), value(object), BacnetCodec.closing(3));
        return complexAck(invoke, BacnetCodec.SERVICE_READ_PROPERTY, payload);
    }

    private byte[] writeProperty(byte[] apdu, int invoke) {
        int objectId = intAt(apdu, 5);
        int position = 12;
        Object value;
        int tag = apdu[position] & 0xFF;
        if (tag == 0x00) {
            value = null;
            position++;
        } else if (tag == 0x44) {
            value = ByteBuffer.wrap(apdu, position + 1, 4).getFloat();
            position += 5;
        } else {
            int length = tag & 0x07;
            int decoded = 0;
            for (int index = 0; index < length; index++) {
                decoded = (decoded << 8) | (apdu[position + 1 + index] & 0xFF);
            }
            value = decoded;
            position += 1 + length;
        }
        position++;
        Integer priority = null;
        if (position + 1 < apdu.length && (apdu[position] & 0xFF) == 0x49) {
            priority = apdu[position + 1] & 0xFF;
        }
        SimObject object = object(objectId);
        if (value == null) {
            // RELEASE：恢复默认值
            object = new SimObject(object.type, object.instance, 10.0f, 0);
        } else if (object.type == BacnetCodec.TYPE_ANALOG_OUTPUT
                || object.type == BacnetCodec.TYPE_ANALOG_VALUE) {
            object = new SimObject(object.type, object.instance, ((Number) value).floatValue(), 0);
        } else {
            object = new SimObject(object.type, object.instance, 0f, ((Number) value).intValue());
        }
        objects.put(object.type + ":" + object.instance, object);
        writes.add(new Write(object.type, object.instance, value, priority));
        return complexAck(invoke, BacnetCodec.SERVICE_WRITE_PROPERTY, new byte[0]);
    }

    private byte[] rpmPayload(int objectId, List<Integer> properties) {
        SimObject object = object(objectId);
        byte[] payload = cat(BacnetCodec.contextObjectId(0, object.type, object.instance),
                BacnetCodec.opening(1));
        byte[] result = new byte[0];
        for (int property : properties) {
            result = cat(result, BacnetCodec.context(2, new byte[] {(byte) property}),
                    BacnetCodec.opening(4), value(object), BacnetCodec.closing(4));
        }
        return cat(payload, result, BacnetCodec.closing(1));
    }

    private static byte[] value(SimObject object) {
        return BacnetCodec.isAnalog(object.type) ? BacnetCodec.appReal(object.analog)
                : BacnetCodec.appEnumerated(object.digital);
    }

    private SimObject object(int objectId) {
        int type = (objectId >>> 22) & 0x3FF;
        int instance = objectId & 0x3FFFFF;
        return objects.getOrDefault(type + ":" + instance, new SimObject(type, instance, 0f, 0));
    }

    private static byte[] iAm(int deviceInstance) {
        byte[] objectId = cat(BacnetCodec.header(12, false, 4),
                ByteBuffer.allocate(4).putInt((BacnetCodec.TYPE_DEVICE << 22) | deviceInstance).array());
        return cat(new byte[] {0x10, 0x00}, objectId, BacnetCodec.appUnsigned(480),
                BacnetCodec.appEnumerated(3), BacnetCodec.appUnsigned(999));
    }

    private static byte[] complexAck(int invoke, int service, byte[] payload) {
        return cat(new byte[] {0x20, 0x00, (byte) invoke, (byte) service}, payload);
    }

    private void send(DatagramPacket request, byte[] apdu) throws IOException {
        byte[] datagram = BacnetCodec.frame(apdu);
        socket.send(new DatagramPacket(datagram, datagram.length, request.getSocketAddress()));
    }

    private static int intAt(byte[] data, int offset) {
        return ByteBuffer.wrap(data, offset, 4).getInt();
    }

    private static byte[] cat(byte[]... parts) {
        int length = 0;
        for (byte[] part : parts) {
            length += part.length;
        }
        byte[] out = new byte[length];
        int offset = 0;
        for (byte[] part : parts) {
            System.arraycopy(part, 0, out, offset, part.length);
            offset += part.length;
        }
        return out;
    }

    @Override
    public void close() {
        running = false;
        socket.close();
        thread.interrupt();
    }

    private static final class SimObject {

        private final int type;

        private final int instance;

        private final float analog;

        private final int digital;

        SimObject(int type, int instance, float analog, int digital) {
            this.type = type;
            this.instance = instance;
            this.analog = analog;
            this.digital = digital;
        }
    }

    record Write(int type, int instance, Object value, Integer priority) {
    }
}
