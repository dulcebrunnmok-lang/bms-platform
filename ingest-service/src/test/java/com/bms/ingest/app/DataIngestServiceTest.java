package com.bms.ingest.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.bms.ingest.domain.DataMessage;
import com.bms.ingest.domain.GatewayRef;
import com.bms.ingest.domain.MessageKind;
import com.bms.ingest.domain.ParsedTopic;
import com.bms.ingest.domain.PointMeta;
import com.bms.ingest.domain.Reading;
import com.bms.ingest.support.FakeCatalog;
import com.bms.ingest.support.InMemorySnapshotStore;
import com.bms.ingest.support.RecordingEventPublisher;
import com.bms.ingest.support.RecordingTimeSeriesRepository;
import com.bms.platform.timeseries.api.PointSample;
import com.bms.platform.timeseries.api.PointValueType;
import com.bms.platform.timeseries.api.QualityCodes;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * T23 核心用例：归属校验、质量码补充、时序写入、快照、变化事件、补传重算。
 */
class DataIngestServiceTest {

    private static final long PROJECT_ID = 1L;
    private static final long GATEWAY_ID = 10L;
    private static final long POINT_ID = 100001L;
    private static final long RECEIVED_AT = 1_735_689_600_500L;
    private static final long SAMPLE_TS = 1_735_689_600_000L;

    private final FakeCatalog catalog = new FakeCatalog()
            .withGateway(new GatewayRef(GATEWAY_ID, PROJECT_ID, "BJ001", "GW01"));
    private final RecordingTimeSeriesRepository repository = new RecordingTimeSeriesRepository();
    private final InMemorySnapshotStore snapshots = new InMemorySnapshotStore();
    private final RecordingEventPublisher events = new RecordingEventPublisher();
    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final IngestMetrics metrics = new IngestMetrics(registry);
    private final Clock clock = Clock.fixed(Instant.ofEpochMilli(RECEIVED_AT), ZoneOffset.UTC);

    private DataIngestService service;

    @BeforeEach
    void setUp() {
        service = new DataIngestService(catalog, repository, snapshots, events, metrics, clock);
    }

    @Test
    void ingest_whenPointOwned_shouldWriteSampleUpdateSnapshotAndPublishChange() {
        catalog.withPoint(analog(POINT_ID, GATEWAY_ID, 0.0, 100.0));

        int written = service.ingest(topic(), message(false, new Reading(POINT_ID, SAMPLE_TS, 23.5, 0)));

        assertThat(written).isEqualTo(1);
        assertThat(repository.written()).singleElement().satisfies(sample -> {
            assertThat(sample.projectId()).isEqualTo(PROJECT_ID);
            assertThat(sample.gatewayId()).isEqualTo(GATEWAY_ID);
            assertThat(sample.type()).isEqualTo(PointValueType.ANALOG);
            assertThat(sample.tsMillis()).isEqualTo(SAMPLE_TS);
            assertThat(sample.rtsMillis()).isEqualTo(RECEIVED_AT);
            assertThat(sample.value()).isEqualTo(23.5);
            assertThat(sample.quality()).isZero();
        });
        assertThat(snapshots.get(POINT_ID).value()).isEqualTo(23.5);
        assertThat(snapshots.get(POINT_ID).rtsMillis()).isEqualTo(RECEIVED_AT);
        assertThat(events.changes()).singleElement().satisfies(change -> {
            assertThat(change.pointId()).isEqualTo(POINT_ID);
            assertThat(change.hasPrevious()).isFalse();
        });
        assertThat(registry.counter("ingest_points_total").count()).isEqualTo(1.0);
    }

    @Test
    void ingest_whenPointBelongsToAnotherGateway_shouldDrop() {
        catalog.withPoint(analog(POINT_ID, 99L, 0.0, 100.0));

        int written = service.ingest(topic(), message(false, new Reading(POINT_ID, SAMPLE_TS, 23.5, 0)));

        assertThat(written).isZero();
        assertThat(repository.written()).isEmpty();
        assertThat(snapshots.get(POINT_ID)).isNull();
        assertThat(dropped("POINT_NOT_OWNED")).isEqualTo(1.0);
    }

    @Test
    void ingest_whenPointDisabled_shouldDrop() {
        catalog.withPoint(new PointMeta(POINT_ID, PROJECT_ID, GATEWAY_ID, PointValueType.ANALOG,
                0.0, 100.0, 5, 60, false));

        assertThat(service.ingest(topic(), message(false, new Reading(POINT_ID, SAMPLE_TS, 23.5, 0))))
                .isZero();
        assertThat(dropped("POINT_DISABLED")).isEqualTo(1.0);
    }

    @Test
    void ingest_whenPointMissing_shouldDrop() {
        assertThat(service.ingest(topic(), message(false, new Reading(POINT_ID, SAMPLE_TS, 23.5, 0))))
                .isZero();
        assertThat(dropped("POINT_NOT_FOUND")).isEqualTo(1.0);
    }

    @Test
    void ingest_whenGatewayUnknown_shouldDropAll() {
        catalog.withPoint(analog(POINT_ID, GATEWAY_ID, 0.0, 100.0));

        int written = service.ingest(new ParsedTopic("BJ001", "GW99", MessageKind.DATA),
                message(false, new Reading(POINT_ID, SAMPLE_TS, 23.5, 0)));

        assertThat(written).isZero();
        assertThat(dropped("UNKNOWN_GATEWAY")).isEqualTo(1.0);
    }

    @Test
    void ingest_whenValueOutOfRange_shouldMarkOutOfRange() {
        catalog.withPoint(analog(POINT_ID, GATEWAY_ID, 0.0, 100.0));

        service.ingest(topic(), message(false, new Reading(POINT_ID, SAMPLE_TS, 120.0, 0)));

        assertThat(repository.written()).singleElement()
                .satisfies(sample -> assertThat(sample.quality()).isEqualTo(QualityCodes.OUT_OF_RANGE));
        assertThat(snapshots.get(POINT_ID).quality()).isEqualTo(QualityCodes.OUT_OF_RANGE);
    }

    @Test
    void ingest_whenBackfill_shouldMarkBackfillAndEnqueueRecompute() {
        catalog.withPoint(analog(POINT_ID, GATEWAY_ID, 0.0, 100.0));

        service.ingest(topic(), message(true, new Reading(POINT_ID, SAMPLE_TS, 23.5, 0)));

        assertThat(repository.written()).singleElement()
                .satisfies(sample -> assertThat(QualityCodes.isBackfill(sample.quality())).isTrue());
        assertThat(repository.recomputeTasks()).singleElement()
                .satisfies(task -> assertThat(task.pointId()).isEqualTo(POINT_ID));
    }

    @Test
    void ingest_whenValueIsNull_shouldSkipTimeSeriesButUpdateSnapshot() {
        catalog.withPoint(analog(POINT_ID, GATEWAY_ID, 0.0, 100.0));

        int written = service.ingest(topic(),
                message(false, new Reading(POINT_ID, SAMPLE_TS, null, QualityCodes.COMM_FAIL)));

        assertThat(written).isZero();
        assertThat(repository.written()).isEmpty();
        assertThat(snapshots.get(POINT_ID).value()).isNull();
        assertThat(snapshots.get(POINT_ID).quality()).isEqualTo(QualityCodes.COMM_FAIL);
        assertThat(events.changes()).hasSize(1);
        assertThat(dropped("NO_VALUE")).isEqualTo(1.0);
    }

    @Test
    void ingest_whenValueUnchanged_shouldNotPublishChange() {
        catalog.withPoint(analog(POINT_ID, GATEWAY_ID, 0.0, 100.0));
        service.ingest(topic(), message(false, new Reading(POINT_ID, SAMPLE_TS, 23.5, 0)));
        events.changes().clear();

        service.ingest(topic(), message(false, new Reading(POINT_ID, SAMPLE_TS + 60_000, 23.5, 0)));
        assertThat(events.changes()).isEmpty();

        service.ingest(topic(), message(false, new Reading(POINT_ID, SAMPLE_TS + 120_000, 24.0, 0)));
        assertThat(events.changes()).singleElement().satisfies(change -> {
            assertThat(change.value()).isEqualTo(24.0);
            assertThat(change.previousValue()).isEqualTo(23.5);
        });
    }

    private double dropped(String reason) {
        return registry.counter("ingest_dropped_total", "reason", reason).count();
    }

    private static PointMeta analog(long pointId, long gatewayId, Double min, Double max) {
        return new PointMeta(pointId, PROJECT_ID, gatewayId, PointValueType.ANALOG, min, max, 5, 60, true);
    }

    private static ParsedTopic topic() {
        return new ParsedTopic("BJ001", "GW01", MessageKind.DATA);
    }

    private static DataMessage message(boolean backfill, Reading reading) {
        return new DataMessage("mid-1", RECEIVED_AT, 42, backfill, List.of(reading));
    }
}
