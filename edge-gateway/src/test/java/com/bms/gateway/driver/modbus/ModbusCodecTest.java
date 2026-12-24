package com.bms.gateway.driver.modbus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class ModbusCodecTest {

    @Test
    void decodesAllDataTypes() {
        assertThat(ModbusCodec.decodeValue(new int[] {0xFFFE}, "int16", null, null))
                .isEqualTo((short) -2);
        assertThat(ModbusCodec.decodeValue(new int[] {0xFFFE}, "uint16", null, null))
                .isEqualTo(65534);
        assertThat(ModbusCodec.decodeValue(new int[] {0xFFFF, 0xFFFE}, "int32", "ABCD", null))
                .isEqualTo(-2);
        assertThat(ModbusCodec.decodeValue(new int[] {0xEE6B, 0x2800}, "uint32", "ABCD", null))
                .isEqualTo(4_000_000_000L);
        assertThat((Float) ModbusCodec.decodeValue(new int[] {0x42F7, 0x0000}, "float32", "ABCD",
                null)).isEqualTo(123.5f);
    }

    @Test
    void appliesAllByteOrders() {
        int[] abcd = new int[] {0x42F7, 0x0000};
        assertThat(ModbusCodec.decodeValue(abcd, "float32", "ABCD", null)).isEqualTo(123.5f);
        assertThat(ModbusCodec.decodeValue(new int[] {0x0000, 0x42F7}, "float32", "CDAB", null))
                .isEqualTo(123.5f);
        assertThat(ModbusCodec.decodeValue(new int[] {0xF742, 0x0000}, "float32", "BADC", null))
                .isEqualTo(123.5f);
        assertThat(ModbusCodec.decodeValue(new int[] {0x0000, 0xF742}, "float32", "DCBA", null))
                .isEqualTo(123.5f);
    }

    @Test
    void roundTripsFloat64InAllByteOrders() {
        for (String order : new String[] {"ABCD", "CDAB", "BADC", "DCBA"}) {
            int[] registers = ModbusCodec.encodeValue(Math.PI, "float64", order);
            assertThat(registers).hasSize(4);
            assertThat((Double) ModbusCodec.decodeValue(registers, "float64", order, null))
                    .isEqualTo(Math.PI);
        }
    }

    @Test
    void decodesBitWithinRegister() {
        assertThat(ModbusCodec.decodeValue(new int[] {0b1010}, "bit", null, 1)).isEqualTo(1);
        assertThat(ModbusCodec.decodeValue(new int[] {0b1010}, "bit", null, 0)).isEqualTo(0);
        assertThatThrownBy(() -> ModbusCodec.decodeValue(new int[] {1}, "bit", null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void encodesWriteRequests() {
        byte[] single = ModbusCodec.writeSingleRegister(1, 1, 6200, 77);
        assertThat(single).hasSize(7 + 5);
        assertThat(single[7]).isEqualTo((byte) 6);
        assertThat(((single[8] & 0xFF) << 8) | (single[9] & 0xFF)).isEqualTo(6200);
        assertThat(((single[10] & 0xFF) << 8) | (single[11] & 0xFF)).isEqualTo(77);

        byte[] multiple = ModbusCodec.writeMultipleRegisters(2, 1, 10, new int[] {1, 2, 3});
        assertThat(multiple[7]).isEqualTo((byte) 16);
        assertThat(multiple[12]).isEqualTo((byte) 6);
        assertThat(((multiple[4] & 0xFF) << 8) | (multiple[5] & 0xFF)).isEqualTo(13);

        byte[] coil = ModbusCodec.writeSingleCoil(3, 1, 4, true);
        assertThat(coil[10]).isEqualTo((byte) 0xFF);
        assertThat(coil[11]).isEqualTo((byte) 0x00);
    }

    @Test
    void decodesReadResponses() {
        byte[] registers = new byte[] {3, 4, 0x00, 0x2A, 0x12, 0x34};
        assertThat(ModbusCodec.decodeRegisters(registers)).containsExactly(42, 0x1234);
        byte[] bits = new byte[] {1, 1, 0b00000101};
        assertThat(ModbusCodec.decodeBits(bits, 3)).containsExactly(true, false, true);
    }

    @Test
    void rejectsUnsupportedDataType() {
        assertThatThrownBy(() -> ModbusCodec.decodeValue(new int[] {1}, "string", null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
