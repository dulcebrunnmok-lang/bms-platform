package com.bms.ingest.mqtt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bms.ingest.app.DataIngestService;
import com.bms.ingest.app.IngestMetrics;
import com.bms.ingest.app.StatusIngestService;
import com.bms.ingest.domain.GatewayRef;
import com.bms.ingest.domain.PointMeta;
import com.bms.ingest.support.FakeCatalog;
import com.bms.ingest.support.InMemoryGatewayStatusStore;
import com.bms.ingest.support.InMemorySnapshotStore;
import com.bms.ingest.support.RecordingEventPublisher;
import com.bms.ingest.support.RecordingTimeSeriesRepository;
import com.bms.platform.timeseries.api.PointValueType;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * T23 分发用例：非法消息只能记指标并 ACK，可恢复故障必须向上抛出（不 ACK，等 Broker 重投）。
 */
class UplinkHandlerTest {

    private static final String MID = "01J8Z3K7Q9ABCDEFGHJKMNPQR0";

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final FakeCatalog catalog = new FakeCatalog()
            .withGateway(new GatewayRef(10L, 1L, "BJ001", "GW01"));
    private final RecordingTimeSeriesRepository repository = new RecordingTimeSeriesRepository();
    private final InMemorySnapshotStore snapshots = new InMemorySnapshotStore();
    private final RecordingEventPublisher events = new RecordingEventPublisher();
    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final IngestMetrics metrics = new IngestMetrics(registry);
    private final Clock clock = Clock.fixed(Instant.ofEpochMilli(1_735_689_600_500L), ZoneOffset.UTC);

    private UplinkHandler handler;

    @BeforeEach
    void setUp() {
        catalog.withPoint(new PointMeta(100001L, 1L, 10L, PointValueType.ANALOG, null, null, 5, 60, true));
        DataIngestService dataIngestService = new DataIngestService(catalog, repository, snapshots, events,
                metrics, clock);
        StatusIngestService statusIngestService =
                new StatusIngestService(catalog, new InMemoryGatewayStatusStore(), clock);
        handler = new UplinkHandler(new TopicParser(),
                new UplinkCodec(objectMapper, MqttSchemaValidator.fromClasspath(objectMapper)),
                dataIngestService, statusIngestService, metrics);
    }

    @Test
    void handle_whenValidData_shouldWriteSample() {
        handler.handle("BJ001/GW01/data", bytes("""
                {"v":1,"mid":"%s","ts":1735689600500,"type":"data",
                 "body":{"cfgVer":1,"bf":false,"pts":[[100001,1735689600000,23.5,0]]}}
                """.formatted(MID)));

        assertThat(repository.written()).hasSize(1);
        assertThat(registry.get("ingest_batch_latency_seconds").timer().count()).isGreaterThan(0L);
    }

    @Test
    void handle_whenInvalidJson_shouldCountDropAndReturn() {
        handler.handle("BJ001/GW01/data", bytes("not-json"));

        assertThat(registry.counter("ingest_dropped_total", "reason", "INVALID_JSON").count())
                .isEqualTo(1.0);
        assertThat(repository.written()).isEmpty();
    }

    @Test
    void handle_whenUnknownTopic_shouldCountBadTopic() {
        handler.handle("BJ001/GW01/cmd", bytes("{}"));

        assertThat(registry.counter("ingest_dropped_total", "reason", "BAD_TOPIC").count()).isEqualTo(1.0);
    }

    @Test
    void handle_whenStoreFails_shouldPropagateSoBrokerRedelivers() {
        RecordingTimeSeriesRepository failing = new RecordingTimeSeriesRepository() {
            @Override
            public void write(java.util.List<com.bms.platform.timeseries.api.PointSample> samples) {
                throw new IllegalStateException("TDengine 不可用");
            }
        };
        UplinkHandler failingHandler = new UplinkHandler(new TopicParser(),
                new UplinkCodec(objectMapper, MqttSchemaValidator.fromClasspath(objectMapper)),
                new DataIngestService(catalog, failing, snapshots, events, metrics, clock),
                new StatusIngestService(catalog, new InMemoryGatewayStatusStore(), clock), metrics);

        assertThatThrownBy(() -> failingHandler.handle("BJ001/GW01/data", bytes("""
                {"v":1,"mid":"%s","ts":1735689600500,"type":"data",
                 "body":{"cfgVer":1,"bf":false,"pts":[[100001,1735689600000,23.5,0]]}}
                """.formatted(MID))))
                .isInstanceOf(IllegalStateException.class);
    }

    private static byte[] bytes(String payload) {
        return payload.getBytes(StandardCharsets.UTF_8);
    }
}
