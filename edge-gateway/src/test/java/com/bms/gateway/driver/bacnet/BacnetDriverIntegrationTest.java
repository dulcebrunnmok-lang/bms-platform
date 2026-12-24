package com.bms.gateway.driver.bacnet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bms.gateway.model.ChannelHealth;
import com.bms.gateway.model.GatewayConfig;
import com.bms.gateway.model.PointSample;
import com.bms.gateway.model.Quality;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class BacnetDriverIntegrationTest {

    private BacnetTestServer server;

    private BacnetDriver driver;

    @BeforeEach
    void setUp() throws IOException {
        server = new BacnetTestServer();
        driver = new BacnetDriver();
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
        params.put("timeoutMs", 500);
        params.put("retries", 0);
        params.put("localPort", 0);
        return new GatewayConfig.ChannelConfig(1L, "bacnet", "BACNET_IP", params);
    }

    private static GatewayConfig.FieldDeviceConfig device() {
        return new GatewayConfig.FieldDeviceConfig(10L, 1L, "ahu",
                Map.of("deviceInstance", 1001), 60);
    }

    private static GatewayConfig.PointConfig point(long id, String objectType, int instance,
            String acquireMode, Map<String, Object> transform) {
        Map<String, Object> address = new HashMap<>();
        address.put("objectType", objectType);
        address.put("objectInstance", instance);
        return new GatewayConfig.PointConfig(id, 10L, "p" + id, "ANALOG", address, transform, null, null,
                null, null, null, acquireMode, 60, 0.0, 900, false, null, true);
    }

    @Test
    void pollsAnalogBinaryAndEnumValues() {
        Map<String, Object> linear = Map.of("type", "LINEAR", "factor", 2.0, "offset", 0.0);
        driver.open(channel(), List.of(device()), List.of(
                point(1, "ANALOG_INPUT", 1, "POLL", linear),
                point(2, "BINARY_INPUT", 3, "POLL", null),
                point(3, "MULTI_STATE_VALUE", 4, "POLL", null)));

        List<PointSample> samples = driver.poll();

        assertThat(samples).hasSize(3);
        assertThat(((Number) samples.get(0).value()).doubleValue()).isEqualTo(43.0);
        assertThat(samples.get(1).value()).isEqualTo(1);
        assertThat(samples.get(2).value()).isEqualTo(2);
        assertThat(samples).allMatch(sample -> sample.quality() == Quality.GOOD);
        assertThat(driver.health().state()).isEqualTo(ChannelHealth.OK);
    }

    @Test
    void writesWithPriorityAndReleases() {
        GatewayConfig.PointConfig output = point(4, "ANALOG_OUTPUT", 2, "POLL", null);
        driver.open(channel(), List.of(device()), List.of(output));

        driver.write(output, 12.5f, 8);
        assertThat(server.writes()).hasSize(1);
        assertThat(server.writes().get(0).value()).isEqualTo(12.5f);
        assertThat(server.writes().get(0).priority()).isEqualTo(8);
        // T31 回读确认：写入后单点读回
        assertThat(((Number) driver.read(output)).doubleValue()).isEqualTo(12.5D);

        assertThatThrownBy(() -> driver.write(output, 1.0f, 7))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("8 和 16");

        driver.release(output, 8);
        assertThat(server.writes().get(server.writes().size() - 1).value()).isNull();
        assertThat(server.writes().get(server.writes().size() - 1).priority()).isEqualTo(8);
    }

    @Test
    void covNotificationSuppliesValueWithoutPolling() {
        GatewayConfig.PointConfig cov = point(5, "ANALOG_INPUT", 1, "COV", null);
        driver.open(channel(), List.of(device()), List.of(cov));
        int requestsAfterOpen = server.rpmRequests();
        assertThat(server.subscriptions()).isEqualTo(1);

        List<PointSample> samples = driver.poll();

        assertThat(samples).hasSize(1);
        assertThat(samples.get(0).value()).isEqualTo(30.5f);
        assertThat(server.rpmRequests()).isEqualTo(requestsAfterOpen);
    }

    @Test
    void discoversDevicesWithWhoIs() {
        driver.open(channel(), List.of(device()), List.of());

        List<BacnetDriver.Discovered> found = driver.discover("127.0.0.1", server.port(), null, null);

        assertThat(found).extracting(BacnetDriver.Discovered::deviceInstance).containsExactly(1001);
    }

    @Test
    void reportsCommFailWhenServerIsDown() {
        GatewayConfig.PointConfig analog = point(1, "ANALOG_INPUT", 1, "POLL", null);
        GatewayConfig.PointConfig binary = point(2, "BINARY_INPUT", 3, "POLL", null);
        driver.open(channel(), List.of(device()), List.of(analog, binary));
        assertThat(driver.poll()).allMatch(sample -> sample.quality() == Quality.GOOD);

        server.close();
        List<PointSample> offline = driver.poll();

        assertThat(offline).hasSize(2);
        assertThat(offline).allMatch(sample -> sample.quality() == Quality.COMM_FAIL);
        assertThat(driver.health().state()).isEqualTo(ChannelHealth.FAILED);
    }
}
