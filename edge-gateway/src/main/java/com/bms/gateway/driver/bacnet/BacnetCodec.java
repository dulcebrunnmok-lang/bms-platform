package com.bms.gateway.driver.bacnet;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * BACnet/IP 编解码：BVLC/NPDU/APDU、ReadPropertyMultiple、WriteProperty（含优先级与 RELEASE）、
 * SubscribeCOV、Who-Is/I-Am 与 COV 通知。
 */
public final class BacnetCodec {

    public static final int SERVICE_I_AM = 0;

    public static final int SERVICE_UNCONFIRMED_COV = 2;

    public static final int SERVICE_SUBSCRIBE_COV = 5;

    public static final int SERVICE_WHO_IS = 8;

    public static final int SERVICE_READ_PROPERTY = 12;

    public static final int SERVICE_READ_PROPERTY_MULTIPLE = 14;

    public static final int SERVICE_WRITE_PROPERTY = 15;

    public static final int PROP_OBJECT_NAME = 77;

    public static final int PROP_PRESENT_VALUE = 85;

    public static final int PROP_PRIORITY_ARRAY = 87;

    public static final int PROP_STATUS_FLAGS = 111;

    public static final int PROP_UNITS = 117;

    public static final int PROP_COV_INCREMENT = 22;

    public static final int PROP_DESCRIPTION = 28;

    public static final int TYPE_ANALOG_INPUT = 0;

    public static final int TYPE_ANALOG_OUTPUT = 1;

    public static final int TYPE_ANALOG_VALUE = 2;

    public static final int TYPE_BINARY_INPUT = 3;

    public static final int TYPE_BINARY_OUTPUT = 4;

    public static final int TYPE_BINARY_VALUE = 5;

    public static final int TYPE_DEVICE = 8;

    public static final int TYPE_MULTI_STATE_INPUT = 13;

    public static final int TYPE_MULTI_STATE_OUTPUT = 14;

    public static final int TYPE_MULTI_STATE_VALUE = 19;

    private static final Map<String, Integer> OBJECT_TYPES = Map.ofEntries(
            Map.entry("ANALOG_INPUT", TYPE_ANALOG_INPUT),
            Map.entry("ANALOG_OUTPUT", TYPE_ANALOG_OUTPUT),
            Map.entry("ANALOG_VALUE", TYPE_ANALOG_VALUE),
            Map.entry("BINARY_INPUT", TYPE_BINARY_INPUT),
            Map.entry("BINARY_OUTPUT", TYPE_BINARY_OUTPUT),
            Map.entry("BINARY_VALUE", TYPE_BINARY_VALUE),
            Map.entry("MULTI_STATE_INPUT", TYPE_MULTI_STATE_INPUT),
            Map.entry("MULTI_STATE_OUTPUT", TYPE_MULTI_STATE_OUTPUT),
            Map.entry("MULTI_STATE_VALUE", TYPE_MULTI_STATE_VALUE));

    private static final Map<String, Integer> PROPERTIES = Map.ofEntries(
            Map.entry("PRESENT_VALUE", PROP_PRESENT_VALUE),
            Map.entry("PRIORITY_ARRAY", PROP_PRIORITY_ARRAY),
            Map.entry("STATUS_FLAGS", PROP_STATUS_FLAGS),
            Map.entry("OBJECT_NAME", PROP_OBJECT_NAME),
            Map.entry("DESCRIPTION", PROP_DESCRIPTION),
            Map.entry("UNITS", PROP_UNITS),
            Map.entry("COV_INCREMENT", PROP_COV_INCREMENT));

    private BacnetCodec() {
    }

    public static Integer objectType(String name) {
        return OBJECT_TYPES.get(name);
    }

    public static Integer propertyId(String name) {
        if (name == null || name.isEmpty()) {
            return PROP_PRESENT_VALUE;
        }
        return PROPERTIES.get(name);
    }

    public static boolean isAnalog(int objectType) {
        return objectType == TYPE_ANALOG_INPUT || objectType == TYPE_ANALOG_OUTPUT
                || objectType == TYPE_ANALOG_VALUE;
    }

    public static boolean isBinary(int objectType) {
        return objectType == TYPE_BINARY_INPUT || objectType == TYPE_BINARY_OUTPUT
                || objectType == TYPE_BINARY_VALUE;
    }

    public record PropertyRef(int propertyId, Integer arrayIndex) {
    }

    public record CovEvent(int objectType, int instance, int propertyId, Object value) {
    }

    public static byte[] readPropertyMultiple(int invokeId, int objectType, int instance,
            List<PropertyRef> refs) {
        byte[] payload = concat(contextObjectId(0, objectType, instance), opening(1));
        for (PropertyRef ref : refs) {
            payload = concat(payload, context(0, bytes(ref.propertyId())));
            if (ref.arrayIndex() != null) {
                payload = concat(payload, context(1, bytes(ref.arrayIndex())));
            }
        }
        payload = concat(payload, closing(1));
        return confirmed(invokeId, SERVICE_READ_PROPERTY_MULTIPLE, payload);
    }

    public static byte[] readProperty(int invokeId, int objectType, int instance, int propertyId,
            Integer arrayIndex) {
        byte[] payload = concat(contextObjectId(0, objectType, instance), context(1, bytes(propertyId)));
        if (arrayIndex != null) {
            payload = concat(payload, context(2, bytes(arrayIndex)));
        }
        return confirmed(invokeId, SERVICE_READ_PROPERTY, payload);
    }

    /** 写入；value 为 null 表示 RELEASE（在指定优先级写入 NULL）。 */
    public static byte[] writeProperty(int invokeId, int objectType, int instance, int propertyId,
            Object value, Integer priority) {
        byte[] payload = concat(contextObjectId(0, objectType, instance), context(1, bytes(propertyId)));
        payload = concat(payload, opening(3));
        payload = concat(payload, value == null ? appNull() : encodeValue(value, objectType));
        payload = concat(payload, closing(3));
        if (priority != null) {
            payload = concat(payload, context(4, bytes(priority)));
        }
        return confirmed(invokeId, SERVICE_WRITE_PROPERTY, payload);
    }

    public static byte[] subscribeCov(int invokeId, int processId, int objectType, int instance,
            int lifetimeSeconds) {
        byte[] payload = concat(context(0, bytes(processId)),
                contextObjectId(1, objectType, instance));
        payload = concat(payload, contextBoolean(2, false));
        payload = concat(payload, context(3, bytes(lifetimeSeconds)));
        return confirmed(invokeId, SERVICE_SUBSCRIBE_COV, payload);
    }

    public static byte[] whoIs(Integer lowLimit, Integer highLimit) {
        byte[] payload = new byte[0];
        if (lowLimit != null) {
            payload = concat(payload, context(0, bytes(lowLimit)));
        }
        if (highLimit != null) {
            payload = concat(payload, context(1, bytes(highLimit)));
        }
        return concat(new byte[] {0x10, (byte) SERVICE_WHO_IS}, payload);
    }

    /** BVLC + NPDU 封装。 */
    public static byte[] frame(byte[] apdu) {
        byte[] npdu = concat(new byte[] {0x01, 0x00}, apdu);
        byte[] datagram = new byte[4 + npdu.length];
        datagram[0] = (byte) 0x81;
        datagram[1] = 0x0A;
        datagram[2] = (byte) (npdu.length >> 8);
        datagram[3] = (byte) npdu.length;
        System.arraycopy(npdu, 0, datagram, 4, npdu.length);
        return datagram;
    }

    /** 从 BVLC 数据报中取出 APDU；非 BACnet/IP 报文返回 null。 */
    public static byte[] apdu(byte[] datagram) {
        if (datagram == null || datagram.length < 6 || (datagram[0] & 0xFF) != 0x81) {
            return null;
        }
        int function = datagram[1] & 0xFF;
        int offset;
        if (function == 0x0A || function == 0x0B) {
            offset = 4;
        } else if (function == 0x04) {
            offset = 10;
        } else {
            return null;
        }
        if (datagram.length <= offset || (datagram[offset] & 0xFF) != 0x01) {
            return null;
        }
        int control = datagram[offset + 1] & 0xFF;
        int position = offset + 2;
        if ((control & 0x20) != 0) {
            if (datagram.length < position + 3) {
                return null;
            }
            position += 2;
            position += 1 + (datagram[position] & 0xFF);
        }
        if ((control & 0x80) != 0 || datagram.length <= position) {
            return null;
        }
        byte[] apdu = new byte[datagram.length - position];
        System.arraycopy(datagram, position, apdu, 0, apdu.length);
        return apdu;
    }

    public static int pduType(byte[] apdu) {
        return (apdu[0] & 0xF0) >> 4;
    }

    public static int invokeId(byte[] apdu) {
        return apdu.length > 2 ? apdu[2] & 0xFF : -1;
    }

    public static int service(byte[] apdu) {
        if (apdu.length < 2) {
            return -1;
        }
        int type = pduType(apdu);
        if (type == 1) {
            return apdu[1] & 0xFF;
        }
        return apdu.length > 3 ? apdu[3] & 0xFF : -1;
    }

    /** 解析 RPM 的 ComplexACK，返回 属性 ID → 值。 */
    public static Map<Integer, Object> parseReadPropertyMultipleAck(byte[] apdu) {
        Reader reader = new Reader(apdu, 4);
        Header objectId = reader.next();
        reader.payload(objectId);
        Map<Integer, Object> values = new LinkedHashMap<>();
        Header opening = reader.next();
        if (!(opening.context() && opening.kind() == Kind.OPENING && opening.number() == 1)) {
            return values;
        }
        while (true) {
            Header header = reader.next();
            if (header.context() && header.kind() == Kind.CLOSING && header.number() == 1) {
                break;
            }
            int propertyId = reader.unsigned(header);
            int mark = reader.position();
            Header maybeIndex = reader.next();
            if (maybeIndex.context() && maybeIndex.kind() == Kind.PRIMITIVE
                    && maybeIndex.number() == 1) {
                reader.unsigned(maybeIndex);
            } else {
                reader.reset(mark);
            }
            Header valueOpening = reader.next();
            if (!(valueOpening.context() && valueOpening.kind() == Kind.OPENING
                    && valueOpening.number() == 4)) {
                break;
            }
            Object value = reader.value();
            reader.next();
            values.put(propertyId, value);
        }
        return values;
    }

    /** 解析 ReadProperty 的 ComplexACK，返回值。 */
    public static Object parseReadPropertyAck(byte[] apdu) {
        Reader reader = new Reader(apdu, 4);
        Header objectId = reader.next();
        reader.payload(objectId);
        Header property = reader.next();
        reader.payload(property);
        int mark = reader.position();
        Header maybeIndex = reader.next();
        if (!(maybeIndex.context() && maybeIndex.kind() == Kind.PRIMITIVE
                && maybeIndex.number() == 2)) {
            reader.reset(mark);
        } else {
            reader.unsigned(maybeIndex);
        }
        reader.next();
        Object value = reader.value();
        return value;
    }

    /** Error PDU 转可读文本；不是 Error PDU 时返回 null。 */
    public static String errorText(byte[] apdu) {
        if (apdu.length < 1 || pduType(apdu) != 5) {
            return null;
        }
        Reader reader = new Reader(apdu, 4);
        Object errorClass = reader.value();
        Object errorCode = reader.value();
        return "BACnet错误 class=" + errorClass + " code=" + errorCode;
    }

    /** 解析 UnconfirmedCOVNotification（只取第一个属性的值）。 */
    public static CovEvent parseCovNotification(byte[] apdu) {
        if (pduType(apdu) != 1 || service(apdu) != SERVICE_UNCONFIRMED_COV) {
            return null;
        }
        Reader reader = new Reader(apdu, 2);
        Header subscriber = reader.next();
        reader.payload(subscriber);
        Header objectId = reader.next();
        byte[] objectIdPayload = reader.payload(objectId);
        int objectType = ((objectIdPayload[0] & 0xFF) << 2) | ((objectIdPayload[1] & 0xC0) >> 6);
        int instance = ((objectIdPayload[1] & 0x3F) << 16) | ((objectIdPayload[2] & 0xFF) << 8)
                | (objectIdPayload[3] & 0xFF);
        Header timeRemaining = reader.next();
        reader.payload(timeRemaining);
        Header opening = reader.next();
        if (!(opening.context() && opening.kind() == Kind.OPENING && opening.number() == 1)) {
            return null;
        }
        Header property = reader.next();
        int propertyId = reader.unsigned(property);
        reader.next();
        Object value = reader.value();
        return new CovEvent(objectType, instance, propertyId, value);
    }

    /** 解析 I-Am 的设备实例号；不是 I-Am 时返回 null。 */
    public static Integer parseIAm(byte[] apdu) {
        if (pduType(apdu) != 1 || service(apdu) != SERVICE_I_AM || apdu.length < 8) {
            return null;
        }
        Reader reader = new Reader(apdu, 2);
        Object value = reader.value();
        return value instanceof Integer instance ? instance : null;
    }

    public static byte[] encodeValue(Object value, int objectType) {
        if (value == null) {
            return appNull();
        }
        if (isAnalog(objectType)) {
            return appReal(((Number) value).floatValue());
        }
        if (isBinary(objectType)) {
            int encoded = Boolean.TRUE.equals(value) ? 1
                    : (value instanceof Number number ? number.intValue() : 0);
            return appEnumerated(encoded);
        }
        if (value instanceof Boolean flag) {
            return appEnumerated(flag ? 1 : 0);
        }
        return appUnsigned(((Number) value).intValue());
    }

    static byte[] confirmed(int invokeId, int service, byte[] payload) {
        return concat(new byte[] {0x00, 0x04, (byte) invokeId, (byte) service}, payload);
    }

    static byte[] contextObjectId(int tag, int objectType, int instance) {
        return context(tag, ByteBuffer.allocate(4).putInt(
                ((objectType & 0x3FF) << 22) | (instance & 0x3FFFFF)).array());
    }

    static byte[] contextBoolean(int tag, boolean value) {
        return new byte[] {(byte) ((tag << 4) | 0x08 | (value ? 1 : 0))};
    }

    static byte[] context(int tag, byte[] payload) {
        return concat(header(tag, true, payload.length), payload);
    }

    static byte[] opening(int tag) {
        return new byte[] {(byte) ((tag << 4) | 0x0E)};
    }

    static byte[] closing(int tag) {
        return new byte[] {(byte) ((tag << 4) | 0x0F)};
    }

    static byte[] appNull() {
        return new byte[] {0x00};
    }

    static byte[] appReal(float value) {
        return concat(header(4, false, 4), ByteBuffer.allocate(4).putFloat(value).array());
    }

    static byte[] appUnsigned(int value) {
        byte[] payload = bytes(value);
        return concat(header(2, false, payload.length), payload);
    }

    static byte[] appEnumerated(int value) {
        byte[] payload = bytes(value);
        return concat(header(9, false, payload.length), payload);
    }

    static byte[] header(int tag, boolean context, int length) {
        int base = (tag << 4) | (context ? 0x08 : 0x00);
        if (length <= 4) {
            return new byte[] {(byte) (base | length)};
        }
        if (length <= 253) {
            return new byte[] {(byte) (base | 0x05), (byte) length};
        }
        return new byte[] {(byte) (base | 0x05), (byte) 0xFE, (byte) (length >> 8), (byte) length};
    }

    private static byte[] bytes(int value) {
        int length = Math.max(1, (32 - Integer.numberOfLeadingZeros(Math.abs(value)) + 7) / 8);
        byte[] payload = new byte[length];
        for (int index = 0; index < length; index++) {
            payload[length - 1 - index] = (byte) (value >> (8 * index));
        }
        return payload;
    }

    private static byte[] concat(byte[] left, byte[] right) {
        byte[] out = new byte[left.length + right.length];
        System.arraycopy(left, 0, out, 0, left.length);
        System.arraycopy(right, 0, out, left.length, right.length);
        return out;
    }

    private enum Kind {
        PRIMITIVE, OPENING, CLOSING
    }

    private record Header(int number, boolean context, int length, Kind kind) {
    }

    /** 标签游标；同时支持应用值与上下文标签。 */
    private static final class Reader {

        private final byte[] data;

        private int position;

        Reader(byte[] data, int offset) {
            this.data = data;
            this.position = offset;
        }

        int position() {
            return position;
        }

        void reset(int value) {
            this.position = value;
        }

        Header next() {
            int first = data[position++] & 0xFF;
            int number = first >> 4;
            boolean context = (first & 0x08) != 0;
            int length = first & 0x07;
            if (number == 15) {
                while ((data[position] & 0xFF) == 0xFE) {
                    position++;
                }
                number = 254 + (data[position++] & 0xFF);
            }
            boolean applicationBoolean = !context && number == 1;
            if (applicationBoolean) {
                length = 0;
            } else if (length == 5) {
                int extended = data[position++] & 0xFF;
                if (extended == 254) {
                    length = ((data[position] & 0xFF) << 8) | (data[position + 1] & 0xFF);
                    position += 2;
                } else if (extended == 255) {
                    length = ((data[position] & 0xFF) << 24) | ((data[position + 1] & 0xFF) << 16)
                            | ((data[position + 2] & 0xFF) << 8) | (data[position + 3] & 0xFF);
                    position += 4;
                } else {
                    length = extended;
                }
            }
            Kind kind = context && length == 6 ? Kind.OPENING
                    : context && length == 7 ? Kind.CLOSING : Kind.PRIMITIVE;
            return new Header(number, context, length, kind);
        }

        byte[] payload() {
            return payload(next());
        }

        byte[] payload(Header header) {
            byte[] out = new byte[header.length()];
            System.arraycopy(data, position, out, 0, header.length());
            position += header.length();
            return out;
        }

        int unsigned(Header header) {
            byte[] payload = payload(header);
            int value = 0;
            for (byte item : payload) {
                value = (value << 8) | (item & 0xFF);
            }
            return value;
        }

        Object value() {
            Header header = next();
            if (!header.context() && header.number() == 1) {
                return null;
            }
            byte[] payload = payload(header);
            return switch (header.number()) {
                case 0 -> null;
                case 2, 9 -> {
                    int value = 0;
                    for (byte item : payload) {
                        value = (value << 8) | (item & 0xFF);
                    }
                    yield value;
                }
                case 4 -> payload.length >= 4 ? ByteBuffer.wrap(payload).getFloat() : null;
                case 12 -> payload.length >= 4
                        ? ByteBuffer.wrap(payload).getInt() & 0x3FFFFF
                        : null;
                default -> new String(payload);
            };
        }
    }
}
