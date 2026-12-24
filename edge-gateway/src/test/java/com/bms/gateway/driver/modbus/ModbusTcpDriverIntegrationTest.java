package com.bms.gateway.driver.modbus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.bms.gateway.model.ChannelHealth;
import com.bms.gateway.model.GatewayConfig;
import com.bms.gateway.model.PointSample;
import com.bms.gateway.model.Quality;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ModbusTcpDriverIntegrationTest {

    private ModbusTestServer server;

    private ModbusTcpDriver driver;

    @BeforeEach
    void setUp() throws IOException {
        server = new ModbusTestServer();
        driver = new ModbusTcpDriver();
    }

    @AfterEach
    void tearDown() {
        driver.close();
        server.close();
    }

    private GatewayConfig.ChannelConfig channel() {
        Map<String, Object> params = new HashMap<>();
        params.put("host", "127.0.0.1");
        params.put("port", server.port());
        params.put("addressGap", 8);
        params.put("timeoutMs", 2000);
        return new GatewayConfig.ChannelConfig(1L, "modbus", "MODBUS_TCP", params);
    }

    private static GatewayConfig.FieldDeviceConfig device() {
        return new GatewayConfig.FieldDeviceConfig(10L, 1L, "meter", Map.of("slaveId", 1), 60);
    }

    private static GatewayConfig.PointConfig point(long id, int function, int address,
            String dataType, String byteOrder, Integer bitIndex, Map<String, Object> transform) {
        Map<String, Object> addressMap = new HashMap<>();
        addressMap.put("functionCode", function);
        addressMap.put("registerAddress", address);
        addressMap.put("dataType", dataType);
        if (byteOrder != null) {
            addressMap.put("byteOrder", byteOrder);
        }
        if (bitIndex != null) {
            addressMap.put("bitIndex", bitIndex);
        }
        return new GatewayConfig.PointConfig(id, 10L, "p" + id, "ANALOG", addressMap, transform, null,
                null, null, null, null, "POLL", 60, 0.0, 900, false, null, true);
    }

    private static GatewayConfig.PointConfig uint16Point(long id, int address) {
        return point(id, 3, address, "uint16", null, null, null);
    }

    @Test
    void pollsFiveThousandPointsWithMergedReads() {
        List<GatewayConfig.PointConfig> points = new ArrayList<>();
        for (int index = 0; index < 5000; index++) {
            server.setHolding(index, (index * 7) & 0xFFFF);
            points.add(uint16Point(index + 1, index));
        }
        driver.open(channel(), List.of(device()), points);

        long started = System.nanoTime();
        List<PointSample> samples = driver.poll();
        long elapsedMs = (System.nanoTime() - started) / 1_000_000L;

        assertThat(samples).hasSize(5000);
        assertThat(samples.get(0).value()).isEqualTo(0);
        assertThat(samples.get(1).value()).isEqualTo(7);
        assertThat(samples.get(4999).value()).isEqualTo((4999 * 7) & 0xFFFF);
        assertThat(samples).allMatch(sample -> sample.quality() == Quality.GOOD);
        assertThat(server.requests()).isLessThanOrEqualTo(41);
        assertThat(elapsedMs).isLessThan(10_000);
        assertThat(driver.health().state()).isEqualTo(ChannelHealth.OK);
    }

    @Test
    void decodesFloatBitCoilAndTransform() {
        server.setHolding(6000, 0x42F7, 0x0000);
        server.setHolding(6010, 0x0000, 0x42F7);
        server.setHolding(6020, 0xF742, 0x0000);
        server.setHolding(6030, 0x0000, 0xF742);
        server.setHolding(6100, 0b1000);
        server.setCoil(5, true);
        server.setDiscrete(6, true);

        Map<String, Object> linear = Map.of("type", "LINEAR", "factor", 0.1, "offset", 1.0);
        List<GatewayConfig.PointConfig> points = List.of(
                point(1, 3, 6000, "float32", "ABCD", null, null),
                point(2, 3, 6010, "float32", "CDAB", null, null),
                point(3, 3, 6020, "float32", "BADC", null, null),
                point(4, 3, 6030, "float32", "DCBA", null, null),
                point(5, 3, 6100, "bit", null, 3, null),
                point(6, 1, 5, "bit", null, null, null),
                point(7, 2, 6, "bit", null, null, linear));
        driver.open(channel(), List.of(device()), points);

        List<PointSample> samples = driver.poll();

        assertThat(samples).hasSize(7);
        assertThat(samples.get(0).value()).isEqualTo(123.5f);
        assertThat(samples.get(1).value()).isEqualTo(123.5f);
        assertThat(samples.get(2).value()).isEqualTo(123.5f);
        assertThat(samples.get(3).value()).isEqualTo(123.5f);
        assertThat(samples.get(4).value()).isEqualTo(1);
        assertThat(samples.get(5).value()).isEqualTo(1);
        assertThat(((Number) samples.get(6).value()).doubleValue()).isCloseTo(1.1, within(1e-9));
    }

    @Test
    void writesRegistersAndCoils() {
        List<GatewayConfig.PointConfig> points = List.of(
                uint16Point(1, 6200),
                point(2, 3, 6210, "float32", "ABCD", null, null),
                point(3, 1, 1, "bit", null, null, null));
        driver.open(channel(), List.of(device()), points);

        driver.write(points.get(0), 77, null);
        driver.write(points.get(1), 1.5f, null);
        driver.write(points.get(2), true, null);

        assertThat(server.holding(6200)).isEqualTo(77);
        assertThat(server.holding(6210)).isEqualTo(0x3FC0);
        assertThat(server.holding(6211)).isEqualTo(0x0000);
        assertThat(server.coil(1)).isTrue();

        // T31 回读确认：写入后单点读回
        assertThat(((Number) driver.read(points.get(0))).intValue()).isEqualTo(77);
        assertThat(((Number) driver.read(points.get(1))).floatValue()).isEqualTo(1.5f);
        assertThat(driver.read(points.get(2))).isEqualTo(1);

        GatewayConfig.PointConfig readOnly = point(4, 4, 1, "uint16", null, null, null);
        assertThatThrownBy(() -> driver.write(readOnly, 1, null))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> driver.release(points.get(0), 8))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void reportsCommFailWhenServerIsDown() {
        server.setHolding(0, 42);
        List<GatewayConfig.PointConfig> points = List.of(uint16Point(1, 0));
        driver.open(channel(), List.of(device()), points);
        assertThat(driver.poll().get(0).quality()).isEqualTo(Quality.GOOD);

        server.close();
        List<PointSample> offline = driver.poll();

        assertThat(offline).hasSize(1);
        assertThat(offline.get(0).quality()).isEqualTo(Quality.COMM_FAIL);
        assertThat(driver.health().state()).isEqualTo(ChannelHealth.FAILED);
    }
}
