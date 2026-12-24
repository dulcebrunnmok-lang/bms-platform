package com.bms.gateway.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bms.gateway.driver.DriverFactory;
import com.bms.gateway.driver.DriverPlugin;
import com.bms.gateway.driver.DriverRegistry;
import com.bms.gateway.model.ChannelHealth;
import com.bms.gateway.model.GatewayConfig;
import com.bms.gateway.model.PointSample;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ConfigValidatorTest {

    private final ConfigValidator validator = new ConfigValidator();

    private static DriverRegistry registry() {
        return new DriverRegistry(List.of(new DriverFactory() {
            @Override
            public String protocol() {
                return "BACNET_IP";
            }

            @Override
            public DriverPlugin create() {
                return new NoopDriver();
            }
        }));
    }

    private static GatewayConfig.ChannelConfig channel(String protocol) {
        return new GatewayConfig.ChannelConfig(10L, "ch", protocol, Map.of());
    }

    private static GatewayConfig.FieldDeviceConfig device() {
        return new GatewayConfig.FieldDeviceConfig(20L, 10L, "dev", Map.of(), 60);
    }

    private static GatewayConfig.PointConfig point(Long id, String valueType, Double deadband,
            Integer heartbeat) {
        return new GatewayConfig.PointConfig(id, 20L, "p", valueType, Map.of(), null, null, null, null,
                null, null, "POLL", 60, deadband, heartbeat, false, null, true);
    }

    @Test
    void rejectsUnsupportedProtocol() {
        GatewayConfig config = new GatewayConfig(
                new GatewayConfig.GatewayInfo(1L, "gw", "gw", 2), List.of(channel("UNKNOWN")),
                List.of(device()), List.of(point(1L, "ANALOG", 0.0, 900)));
        assertThatThrownBy(() -> validator.validate(config, registry()))
                .isInstanceOf(ConfigValidator.RejectedException.class)
                .hasMessageContaining("PROTOCOL_UNSUPPORTED");
    }

    @Test
    void rejectsInvalidGatewayInfo() {
        GatewayConfig config = new GatewayConfig(null, List.of(), List.of(), List.of());
        assertThatThrownBy(() -> validator.validate(config, registry()))
                .isInstanceOf(ConfigValidator.RejectedException.class);
    }

    @Test
    void dropsInvalidPointAndKeepsOthers() {
        GatewayConfig config = new GatewayConfig(
                new GatewayConfig.GatewayInfo(1L, "gw", "gw", 3), List.of(channel("BACNET_IP")),
                List.of(device()),
                List.of(point(1L, "ANALOG", 0.5, 900), point(2L, "MYSTERY", 0.5, 900)));
        ConfigValidator.Result result = validator.validate(config, registry());
        assertThat(result.partial()).isTrue();
        assertThat(result.config().points()).extracting(GatewayConfig.PointConfig::id).containsExactly(1L);
        assertThat(result.errors()).extracting(error -> error.code()).containsExactly("VALUE_TYPE_INVALID");
    }

    @Test
    void rejectsPointOfUnknownDevice() {
        GatewayConfig config = new GatewayConfig(
                new GatewayConfig.GatewayInfo(1L, "gw", "gw", 4), List.of(channel("BACNET_IP")),
                List.of(), List.of(point(1L, "ANALOG", 0.0, 900)));
        ConfigValidator.Result result = validator.validate(config, registry());
        assertThat(result.config().points()).isEmpty();
        assertThat(result.errors()).extracting(error -> error.code()).containsExactly("DEVICE_NOT_FOUND");
    }

    @Test
    void acceptsValidConfig() {
        GatewayConfig config = new GatewayConfig(
                new GatewayConfig.GatewayInfo(1L, "gw", "gw", 5), List.of(channel("BACNET_IP")),
                List.of(device()), List.of(point(1L, "ANALOG", 0.0, 900)));
        ConfigValidator.Result result = validator.validate(config, registry());
        assertThat(result.partial()).isFalse();
        assertThat(result.config().points()).hasSize(1);
    }

    private static final class NoopDriver implements DriverPlugin {

        @Override
        public void open(GatewayConfig.ChannelConfig channel,
                List<GatewayConfig.FieldDeviceConfig> devices, List<GatewayConfig.PointConfig> points) {
        }

        @Override
        public List<PointSample> poll() {
            return new ArrayList<>();
        }

        @Override
        public void write(GatewayConfig.PointConfig point, Object value, Integer priority) {
        }

        @Override
        public Object read(GatewayConfig.PointConfig point) {
            return null;
        }

        @Override
        public void release(GatewayConfig.PointConfig point, Integer priority) {
        }

        @Override
        public ChannelHealth health() {
            return ChannelHealth.ok(0, 0);
        }

        @Override
        public void close() {
        }
    }
}
