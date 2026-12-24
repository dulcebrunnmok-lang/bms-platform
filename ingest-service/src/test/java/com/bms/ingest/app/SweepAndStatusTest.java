package com.bms.ingest.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.bms.ingest.domain.GatewayRef;
import com.bms.ingest.domain.GatewaySnapshot;
import com.bms.ingest.domain.MessageKind;
import com.bms.ingest.domain.ParsedTopic;
import com.bms.ingest.domain.PointMeta;
import com.bms.ingest.domain.Snapshot;
import com.bms.ingest.domain.StatusMessage;
import com.bms.ingest.domain.GatewayStatus;
import com.bms.ingest.support.FakeCatalog;
import com.bms.ingest.support.InMemoryGatewayStatusStore;
import com.bms.ingest.support.InMemorySnapshotStore;
import com.bms.ingest.support.RecordingEventPublisher;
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
 * T23 定时任务用例：STALE 标记、网关离线判定与状态写入（domain-model 7.3、mqtt-protocol.md 5.2）。
 */
class SweepAndStatusTest {

    private static final long PROJECT_ID = 1L;
    private static final long GATEWAY_ID = 10L;
    private static final long POINT_ID = 100001L;
    private static final long NOW = 1_735_689_700_000L;

    private final FakeCatalog catalog = new FakeCatalog()
            .withGateway(new GatewayRef(GATEWAY_ID, PROJECT_ID, "BJ001", "GW01"));
    private final InMemorySnapshotStore snapshots = new InMemorySnapshotStore();
    private final InMemoryGatewayStatusStore gatewayStore = new InMemoryGatewayStatusStore();
    private final RecordingEventPublisher events = new RecordingEventPublisher();
    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final IngestMetrics metrics = new IngestMetrics(registry);
    private final Clock clock = Clock.fixed(Instant.ofEpochMilli(NOW), ZoneOffset.UTC);

    private StaleSweeper sweeper;
    private GatewayOfflineScanner offlineScanner;
    private StatusIngestService statusService;

    @BeforeEach
    void setUp() {
        sweeper = new StaleSweeper(snapshots, catalog, events, metrics);
        offlineScanner = new GatewayOfflineScanner(gatewayStore, metrics);
        statusService = new StatusIngestService(catalog, gatewayStore, clock);
    }

    @Test
    void sweep_whenHeartbeatTimeout_shouldMarkStaleAndPublishQualityChange() {
        catalog.withPoint(meta(60));
        // 2 × max(poll 5s, heartbeat 60s) = 120s；快照已 121 秒未更新
        snapshots.write(List.of(new Snapshot(POINT_ID, 23.5, NOW - 200_000, QualityCodes.GOOD, NOW - 121_000)));

        int marked = sweeper.sweep(NOW);

        assertThat(marked).isEqualTo(1);
        assertThat(snapshots.get(POINT_ID).quality()).isEqualTo(QualityCodes.STALE);
        assertThat(events.changes()).singleElement()
                .satisfies(change -> assertThat(change.quality()).isEqualTo(QualityCodes.STALE));
        assertThat(registry.counter("ingest_stale_marked_total").count()).isEqualTo(1.0);
    }

    @Test
    void sweep_whenWithinTimeout_shouldKeepGood() {
        catalog.withPoint(meta(60));
        snapshots.write(List.of(new Snapshot(POINT_ID, 23.5, NOW - 10_000, QualityCodes.GOOD, NOW - 10_000)));

        assertThat(sweeper.sweep(NOW)).isZero();
        assertThat(snapshots.get(POINT_ID).quality()).isEqualTo(QualityCodes.GOOD);
    }

    @Test
    void sweep_whenAlreadyStale_shouldBeIdempotent() {
        catalog.withPoint(meta(60));
        snapshots.write(List.of(new Snapshot(POINT_ID, 23.5, NOW - 200_000,
                QualityCodes.STALE, NOW - 121_000)));

        assertThat(sweeper.sweep(NOW)).isZero();
        assertThat(events.changes()).isEmpty();
    }

    @Test
    void sweep_whenPointDisabled_shouldNotMarkStale() {
        catalog.withPoint(new PointMeta(POINT_ID, PROJECT_ID, GATEWAY_ID, PointValueType.ANALOG,
                null, null, 5, 60, false));
        snapshots.write(List.of(new Snapshot(POINT_ID, 23.5, NOW - 200_000, QualityCodes.GOOD, NOW - 121_000)));

        assertThat(sweeper.sweep(NOW)).isZero();
    }

    @Test
    void status_whenOnline_shouldSaveGatewaySnapshot() {
        boolean saved = statusService.ingest(new ParsedTopic("BJ001", "GW01", MessageKind.STATUS),
                new StatusMessage("mid-1", NOW, new GatewayStatus("ONLINE", null, "1.0.3", 42L, -35L,
                        86_400L, 12.5, 41.0, 23.0, 0L, List.of())));

        assertThat(saved).isTrue();
        GatewaySnapshot snapshot = gatewayStore.get(GATEWAY_ID);
        assertThat(snapshot.state()).isEqualTo("ONLINE");
        assertThat(snapshot.lastSeenMillis()).isEqualTo(NOW);
        assertThat(snapshot.appliedCfgVer()).isEqualTo(42L);
    }

    @Test
    void status_whenGatewayUnknown_shouldBeIgnored() {
        assertThat(statusService.ingest(new ParsedTopic("BJ001", "GW99", MessageKind.STATUS),
                new StatusMessage("mid-1", NOW, new GatewayStatus("ONLINE", null, null, null, null,
                        null, null, null, null, null, List.of())))).isFalse();
        assertThat(gatewayStore.snapshotAll()).isEmpty();
    }

    @Test
    void offlineScan_whenHeartbeatExceeded_shouldMarkOffline() {
        gatewayStore.save(new GatewaySnapshot(GATEWAY_ID, "ONLINE", null, NOW - 91_000, 42L, "1.0.3",
                -35L, 86_400L, 12.5, 41.0, 23.0, 0L, List.of()));

        int offline = offlineScanner.scan(NOW, 90_000);

        assertThat(offline).isEqualTo(1);
        assertThat(gatewayStore.get(GATEWAY_ID).state()).isEqualTo("OFFLINE");
        assertThat(gatewayStore.get(GATEWAY_ID).reason()).isEqualTo(GatewaySnapshot.REASON_TIMEOUT);
        assertThat(registry.counter("ingest_gateway_offline_total").count()).isEqualTo(1.0);
    }

    @Test
    void offlineScan_whenRecentlySeen_shouldKeepOnline() {
        gatewayStore.save(new GatewaySnapshot(GATEWAY_ID, "ONLINE", null, NOW - 30_000, 42L, "1.0.3",
                null, null, null, null, null, null, List.of()));

        assertThat(offlineScanner.scan(NOW, 90_000)).isZero();
        assertThat(gatewayStore.get(GATEWAY_ID).state()).isEqualTo("ONLINE");
    }

    private static PointMeta meta(int heartbeatSeconds) {
        return new PointMeta(POINT_ID, PROJECT_ID, GATEWAY_ID, PointValueType.ANALOG, null, null, 5,
                heartbeatSeconds, true);
    }
}
