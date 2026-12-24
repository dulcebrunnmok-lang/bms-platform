package com.bms.gateway.driver.modbus;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Modbus TCP 编解码（MBAP + PDU）：寄存器合并读取、全部数据类型与字节序（ABCD/CDAB/BADC/DCBA）。
 */
public final class ModbusCodec {

    public static final int FC_READ_COILS = 1;

    public static final int FC_READ_DISCRETE = 2;

    public static final int FC_READ_HOLDING = 3;

    public static final int FC_READ_INPUT = 4;

    public static final int FC_WRITE_COIL = 5;

    public static final int FC_WRITE_REGISTER = 6;

    public static final int FC_WRITE_COILS = 15;

    public static final int FC_WRITE_REGISTERS = 16;

    private ModbusCodec() {
    }

    public static byte[] readRequest(int transactionId, int unitId, int function, int address,
            int quantity) {
        byte[] pdu = new byte[] {(byte) function, high(address), low(address), high(quantity),
                low(quantity)};
        return frame(transactionId, unitId, pdu);
    }

    public static byte[] writeSingleCoil(int transactionId, int unitId, int address, boolean value) {
        int encoded = value ? 0xFF00 : 0x0000;
        byte[] pdu = new byte[] {(byte) FC_WRITE_COIL, high(address), low(address),
                high(encoded), low(encoded)};
        return frame(transactionId, unitId, pdu);
    }

    public static byte[] writeSingleRegister(int transactionId, int unitId, int address, int value) {
        byte[] pdu = new byte[] {(byte) FC_WRITE_REGISTER, high(address), low(address), high(value),
                low(value)};
        return frame(transactionId, unitId, pdu);
    }

    public static byte[] writeMultipleRegisters(int transactionId, int unitId, int address,
            int[] values) {
        byte[] pdu = new byte[6 + values.length * 2];
        pdu[0] = (byte) FC_WRITE_REGISTERS;
        pdu[1] = high(address);
        pdu[2] = low(address);
        pdu[3] = high(values.length);
        pdu[4] = low(values.length);
        pdu[5] = (byte) (values.length * 2);
        for (int index = 0; index < values.length; index++) {
            pdu[6 + index * 2] = high(values[index]);
            pdu[7 + index * 2] = low(values[index]);
        }
        return frame(transactionId, unitId, pdu);
    }

    public static byte[] writeMultipleCoils(int transactionId, int unitId, int address,
            boolean[] values) {
        int byteCount = (values.length + 7) / 8;
        byte[] pdu = new byte[6 + byteCount];
        pdu[0] = (byte) FC_WRITE_COILS;
        pdu[1] = high(address);
        pdu[2] = low(address);
        pdu[3] = high(values.length);
        pdu[4] = low(values.length);
        pdu[5] = (byte) byteCount;
        for (int index = 0; index < values.length; index++) {
            if (values[index]) {
                pdu[6 + index / 8] |= (byte) (1 << (index % 8));
            }
        }
        return frame(transactionId, unitId, pdu);
    }

    public static byte[] frame(int transactionId, int unitId, byte[] pdu) {
        byte[] frame = new byte[7 + pdu.length];
        frame[0] = high(transactionId);
        frame[1] = low(transactionId);
        frame[2] = 0;
        frame[3] = 0;
        int length = pdu.length + 1;
        frame[4] = high(length);
        frame[5] = low(length);
        frame[6] = (byte) unitId;
        System.arraycopy(pdu, 0, frame, 7, pdu.length);
        return frame;
    }

    public static int[] decodeRegisters(byte[] pdu) {
        int count = pdu[1] & 0xFF;
        int[] registers = new int[count / 2];
        for (int index = 0; index < registers.length; index++) {
            registers[index] = ((pdu[2 + index * 2] & 0xFF) << 8) | (pdu[3 + index * 2] & 0xFF);
        }
        return registers;
    }

    public static boolean[] decodeBits(byte[] pdu, int quantity) {
        boolean[] bits = new boolean[quantity];
        for (int index = 0; index < quantity; index++) {
            bits[index] = (pdu[2 + index / 8] & (1 << (index % 8))) != 0;
        }
        return bits;
    }

    public static int registerCount(String dataType) {
        return switch (dataType == null ? "" : dataType) {
            case "int32", "uint32", "float32" -> 2;
            case "float64" -> 4;
            default -> 1;
        };
    }

    /** 按点位地址解码数值；无法解码时抛出 {@link IllegalArgumentException}。 */
    public static Object decodeValue(int[] registers, String dataType, String byteOrder,
            Integer bitIndex) {
        return switch (dataType == null ? "" : dataType) {
            case "int16" -> (short) registers[0];
            case "uint16" -> registers[0] & 0xFFFF;
            case "bit" -> (registers[required(bitIndex) / 16] >> (bitIndex % 16)) & 0x1;
            case "int32" -> ByteBuffer.wrap(ordered(registers, 2, byteOrder)).getInt();
            case "uint32" -> Integer.toUnsignedLong(
                    ByteBuffer.wrap(ordered(registers, 2, byteOrder)).getInt());
            case "float32" -> ByteBuffer.wrap(ordered(registers, 2, byteOrder)).getFloat();
            case "float64" -> ByteBuffer.wrap(ordered(registers, 4, byteOrder)).getDouble();
            default -> throw new IllegalArgumentException("不支持的 Modbus 数据类型：" + dataType);
        };
    }

    /** 按数据类型编码为寄存器数组（写入使用）。 */
    public static int[] encodeValue(Object value, String dataType, String byteOrder) {
        int[] registers = switch (dataType == null ? "" : dataType) {
            case "bit" -> new int[] {Boolean.TRUE.equals(value)
                    || (value instanceof Number number && number.intValue() != 0) ? 1 : 0};
            case "int16", "uint16" -> new int[] {((Number) value).intValue() & 0xFFFF};
            case "int32", "uint32" -> words(intToBytes(((Number) value).intValue()), byteOrder);
            case "float32" -> words(floatToBytes(((Number) value).floatValue()), byteOrder);
            case "float64" -> words(doubleToBytes(((Number) value).doubleValue()), byteOrder);
            default -> throw new IllegalArgumentException("不支持的 Modbus 数据类型：" + dataType);
        };
        return registers;
    }

    private static byte[] ordered(int[] registers, int count, String byteOrder) {
        byte[] raw = new byte[count * 2];
        for (int index = 0; index < count; index++) {
            raw[index * 2] = (byte) (registers[index] >> 8);
            raw[index * 2 + 1] = (byte) registers[index];
        }
        return reorder(raw, byteOrder);
    }

    private static int[] words(byte[] raw, String byteOrder) {
        byte[] ordered = reorder(raw, byteOrder);
        int[] registers = new int[ordered.length / 2];
        for (int index = 0; index < registers.length; index++) {
            registers[index] = ((ordered[index * 2] & 0xFF) << 8) | (ordered[index * 2 + 1] & 0xFF);
        }
        return registers;
    }

    /**
     * 字节序变换（自反）：ABCD 原序；BADC 每个寄存器内字节交换；CDAB 每 4 字节内两个寄存器交换；
     * DCBA 整体反转。
     */
    static byte[] reorder(byte[] raw, String byteOrder) {
        byte[] out = raw.clone();
        switch (byteOrder == null ? "ABCD" : byteOrder) {
            case "BADC" -> {
                for (int index = 0; index + 1 < out.length; index += 2) {
                    swap(out, index, index + 1);
                }
            }
            case "CDAB" -> {
                for (int index = 0; index + 3 < out.length; index += 4) {
                    swap(out, index, index + 2);
                    swap(out, index + 1, index + 3);
                }
            }
            case "DCBA" -> {
                for (int index = 0, end = out.length - 1; index < end; index++, end--) {
                    swap(out, index, end);
                }
            }
            default -> {
                // ABCD 不做变换
            }
        }
        return out;
    }

    private static byte[] intToBytes(int value) {
        return new byte[] {(byte) (value >> 24), (byte) (value >> 16), (byte) (value >> 8),
                (byte) value};
    }

    private static byte[] floatToBytes(float value) {
        return ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putFloat(value).array();
    }

    private static byte[] doubleToBytes(double value) {
        return ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).putDouble(value).array();
    }

    private static int required(Integer bitIndex) {
        if (bitIndex == null || bitIndex < 0 || bitIndex > 15) {
            throw new IllegalArgumentException("dataType=bit 时必须提供 0~15 的 bitIndex");
        }
        return bitIndex;
    }

    private static void swap(byte[] bytes, int left, int right) {
        byte temporary = bytes[left];
        bytes[left] = bytes[right];
        bytes[right] = temporary;
    }

    private static byte high(int value) {
        return (byte) ((value >> 8) & 0xFF);
    }

    private static byte low(int value) {
        return (byte) (value & 0xFF);
    }
}
