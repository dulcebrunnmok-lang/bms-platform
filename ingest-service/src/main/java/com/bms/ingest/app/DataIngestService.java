package com.bms.ingest.app;

import com.bms.ingest.domain.DataMessage;
import com.bms.ingest.domain.GatewayRef;
import com.bms.ingest.domain.ParsedTopic;
import com.bms.ingest.domain.PointChange;
import com.bms.ingest.domain.PointMeta;
import com.bms.ingest.domain.Reading;
import com.bms.ingest.domain.Snapshot;
import com.bms.platform.timeseries.api.PointSample;
import com.bms.platform.timeseries.api.QualityCodes;
import com.bms.platform.timeseries.api.TimeSeriesRepository;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 数据接入主流程（mqtt-protocol.md 4，domain-model 修订 A1、7.3，domain-model 10.4、第 11 节）。
 *
 * <p>处理顺序：点位归属校验 → 质量码补充（OUT_OF_RANGE / BACKFILL）→ 写 TDengine →
 * 更新 Redis 快照 → 发布变化事件。先落库再更新快照与事件，保证“已 ACK 的消息一定已入库”；
 * 任何一步抛异常都不 ACK，由 MQTT 重投（TDengine 按 {@code (pointId, ts)} 幂等覆盖）。
 *
 * <p>带 BACKFILL 质量位的数据由 {@link TimeSeriesRepository#write} 写入重算队列（domain-model 10.4），
 * 本类不重复入队。
 */
public class DataIngestService {

    private static final Logger log = LoggerFactory.getLogger(DataIngestService.class);

    /** 时钟偏差计数阈值（mqtt-protocol.md 9：|rts - ts| > 5 分钟）。 */
    static final long CLOCK_SKEW_THRESHOLD_MS = Duration.ofMinutes(5).toMillis();

    private final PointCatalog catalog;
    private final TimeSeriesRepository repository;
    private final SnapshotStore snapshots;
    private final ChangeEventPublisher events;
    private final IngestMetrics metrics;
    private final Clock clock;

    public DataIngestService(PointCatalog catalog, TimeSeriesRepository repository, SnapshotStore snapshots,
            ChangeEventPublisher events, IngestMetrics metrics, Clock clock) {
        this.catalog = catalog;
        this.repository = repository;
        this.snapshots = snapshots;
        this.events = events;
        this.metrics = metrics;
        this.clock = clock;
    }

    /**
     * 处理一条 data 消息。
     *
     * @return 实际写入时序库的点位数（值为 null 的通讯失败读数只更新快照与事件）
     */
    public int ingest(ParsedTopic topic, DataMessage message) {
        long receivedAt = clock.millis();
        Optional<GatewayRef> gatewayOpt = catalog.gateway(topic.projectCode(), topic.gatewayCode());
        if (gatewayOpt.isEmpty()) {
            metrics.dropped(DropReason.UNKNOWN_GATEWAY, message.points().size());
            return 0;
        }
        GatewayRef gateway = gatewayOpt.get();

        List<Accepted> accepted = new ArrayList<>(message.points().size());
        int notFound = 0;
        int disabled = 0;
        int notOwned = 0;
        for (Reading reading : message.points()) {
            Optional<PointMeta> metaOpt = catalog.point(reading.pointId());
            if (metaOpt.isEmpty()) {
                notFound++;
                continue;
            }
            PointMeta meta = metaOpt.get();
            // 领域不变量 8：跨实体引用必须属于同一个 project_id
            if (meta.projectId() != gateway.projectId() || meta.gatewayId() != gateway.id()) {
                notOwned++;
                continue;
            }
            if (!meta.enabled()) {
                disabled++;
                continue;
            }
            accepted.add(new Accepted(meta, reading, qualityOf(meta, reading, message.backfill())));
        }
        metrics.dropped(DropReason.POINT_NOT_FOUND, notFound);
        metrics.dropped(DropReason.POINT_NOT_OWNED, notOwned);
        metrics.dropped(DropReason.POINT_DISABLED, disabled);
        if (accepted.isEmpty()) {
            return 0;
        }

        List<PointSample> samples = samplesOf(gateway, accepted, receivedAt);
        metrics.dropped(DropReason.NO_VALUE, accepted.size() - samples.size());
        metrics.accepted(samples.size());
        if (message.backfill()) {
            metrics.backfilled(samples.size());
        }
        if (Math.abs(receivedAt - message.sentAt()) > CLOCK_SKEW_THRESHOLD_MS) {
            metrics.clockSkew(samples.size());
        }

        List<Long> pointIds = accepted.stream().map(a -> a.meta().pointId()).toList();
        Map<Long, Snapshot> previous = snapshots.read(pointIds);

        List<Snapshot> nextSnapshots = new ArrayList<>(accepted.size());
        List<PointChange> changes = new ArrayList<>();
        for (Accepted item : accepted) {
            Snapshot snapshot = new Snapshot(item.meta().pointId(), item.reading().value(),
                    item.reading().ts(), item.quality(), receivedAt);
            nextSnapshots.add(snapshot);
            Snapshot before = previous.get(item.meta().pointId());
            if (isChanged(before, snapshot)) {
                changes.add(new PointChange(snapshot.pointId(), snapshot.value(), snapshot.tsMillis(),
                        snapshot.quality(), before == null ? null : before.value(), before != null));
            }
        }

        repository.write(samples);
        snapshots.write(nextSnapshots);
        events.publish(gateway.projectId(), changes);
        if (log.isDebugEnabled()) {
            log.debug("接入完成 mid={} 写入 {} 点，变化 {} 条，丢弃 未找到 {} / 非本网关 {} / 停用 {}",
                    message.mid(), samples.size(), changes.size(), notFound, notOwned, disabled);
        }
        return samples.size();
    }

    /** 平台补充质量位：OUT_OF_RANGE 在平台侧计算（domain-model 7.3 规则）。 */
    private static int qualityOf(PointMeta meta, Reading reading, boolean backfill) {
        int quality = reading.quality();
        if (reading.value() != null && meta.outOfRange(reading.value())) {
            quality |= QualityCodes.OUT_OF_RANGE;
        }
        if (backfill) {
            quality |= QualityCodes.BACKFILL;
        }
        return quality;
    }

    private static boolean isChanged(Snapshot before, Snapshot after) {
        if (before == null) {
            return true;
        }
        if (before.quality() != after.quality()) {
            return true;
        }
        if (before.value() == null || after.value() == null) {
            return before.value() != after.value();
        }
        return Double.compare(before.value(), after.value()) != 0;
    }

    /** 值为 null（通讯失败）的读数不写时序库：没有可用工程量，只更新快照与事件。 */
    private static List<PointSample> samplesOf(GatewayRef gateway, List<Accepted> accepted, long receivedAt) {
        List<PointSample> samples = new ArrayList<>(accepted.size());
        for (Accepted item : accepted) {
            if (item.reading().value() == null) {
                continue;
            }
            samples.add(new PointSample(gateway.projectId(), item.meta().pointId(), gateway.id(),
                    item.meta().valueType(), item.reading().ts(), receivedAt, item.reading().value(),
                    item.quality()));
        }
        return samples;
    }

    /** 通过校验的读数及其元数据。 */
    private record Accepted(PointMeta meta, Reading reading, int quality) {
    }

    /** 丢弃原因：固定枚举，避免指标标签高基数。 */
    public static final class DropReason {
        public static final String UNKNOWN_GATEWAY = "UNKNOWN_GATEWAY";
        public static final String POINT_NOT_FOUND = "POINT_NOT_FOUND";
        public static final String POINT_NOT_OWNED = "POINT_NOT_OWNED";
        public static final String POINT_DISABLED = "POINT_DISABLED";
        public static final String NO_VALUE = "NO_VALUE";

        private DropReason() {
        }
    }
}
