package com.bms.gateway.core;

import static org.assertj.core.api.Assertions.assertThat;

import com.bms.gateway.model.GatewayConfig;
import com.bms.gateway.model.PointSample;
import com.bms.gateway.model.Quality;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PointRuntimeTest {

    private static GatewayConfig.PointConfig point(String valueType, Double deadband, Integer heartbeat) {
        return new GatewayConfig.PointConfig(1L, 2L, "p", valueType, Map.of(), null, null, null, null, null,
                null, "POLL", 60, deadband, heartbeat, false, null, true);
    }

    @Test
    void analogReportsWhenDeadbandExceeded() {
        PointRuntime runtime = new PointRuntime(point("ANALOG", 0.5, 900));
        assertThat(runtime.accept(new PointSample(1, 1000, 20.0, Quality.GOOD), 1_000)).isTrue();
        assertThat(runtime.accept(new PointSample(1, 1000, 20.2, Quality.GOOD), 2_000)).isFalse();
        assertThat(runtime.accept(new PointSample(1, 1000, 20.6, Quality.GOOD), 3_000)).isTrue();
    }

    @Test
    void analogHeartbeatForcesReport() {
        PointRuntime runtime = new PointRuntime(point("ANALOG", 1.0, 10));
        runtime.accept(new PointSample(1, 1000, 20.0, Quality.GOOD), 0);
        assertThat(runtime.accept(new PointSample(1, 1000, 20.0, Quality.GOOD), 9_000)).isFalse();
        assertThat(runtime.accept(new PointSample(1, 1000, 20.0, Quality.GOOD), 10_000)).isTrue();
    }

    @Test
    void digitalReportsOnChange() {
        PointRuntime runtime = new PointRuntime(point("DIGITAL", null, 900));
        runtime.accept(new PointSample(1, 1000, 0, Quality.GOOD), 0);
        assertThat(runtime.accept(new PointSample(1, 1000, 0, Quality.GOOD), 1_000)).isFalse();
        assertThat(runtime.accept(new PointSample(1, 1000, 1, Quality.GOOD), 2_000)).isTrue();
    }

    @Test
    void accumReportsEveryChangedReading() {
        PointRuntime runtime = new PointRuntime(point("ACCUM", 100.0, 900));
        runtime.accept(new PointSample(1, 1000, 100.0, Quality.GOOD), 0);
        assertThat(runtime.accept(new PointSample(1, 1000, 100.1, Quality.GOOD), 1_000)).isTrue();
    }

    @Test
    void qualityChangeReportsImmediately() {
        PointRuntime runtime = new PointRuntime(point("ANALOG", 100.0, 900));
        runtime.accept(new PointSample(1, 1000, 20.0, Quality.GOOD), 0);
        assertThat(runtime.accept(new PointSample(1, 2000, 20.0, Quality.COMM_FAIL), 1_000)).isTrue();
        assertThat(runtime.accept(new PointSample(1, 3000, 20.0, Quality.COMM_FAIL), 2_000)).isFalse();
    }
}
