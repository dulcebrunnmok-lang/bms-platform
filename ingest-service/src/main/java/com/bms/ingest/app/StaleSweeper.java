package com.bms.ingest.app;

import com.bms.ingest.domain.PointChange;
import com.bms.ingest.domain.PointMeta;
import com.bms.ingest.domain.Snapshot;
import com.bms.platform.timeseries.api.QualityCodes;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * STALE 定时扫描（domain-model 7.3：超过 {@code 2 × max(poll_s, heartbeat_s)} 未更新）。
 *
 * <p>STALE 由平台设置而不是网关：网关断线时不会再发数据，只有平台知道“这条快照多久没有更新”。
 * 快照不设过期时间（domain-model 第 11 节），因此本任务只修改质量码，不删除键。
 */
public class StaleSweeper {

    /** 单轮扫描的最大快照数，避免一次扫描占用过多内存。 */
    static final int SCAN_LIMIT = 10_000;

    private final SnapshotStore snapshots;
    private final PointCatalog catalog;
    private final ChangeEventPublisher events;
    private final IngestMetrics metrics;

    public StaleSweeper(SnapshotStore snapshots, PointCatalog catalog, ChangeEventPublisher events,
            IngestMetrics metrics) {
        this.snapshots = snapshots;
        this.catalog = catalog;
        this.events = events;
        this.metrics = metrics;
    }

    /**
     * 扫描一轮。
     *
     * @return 本轮新标记为 STALE 的点位数
     */
    public int sweep(long nowMillis) {
        List<Snapshot> all = snapshots.scan(SCAN_LIMIT);
        List<Snapshot> updated = new ArrayList<>();
        Map<Long, List<PointChange>> changesByProject = new LinkedHashMap<>();
        for (Snapshot snapshot : all) {
            if ((snapshot.quality() & QualityCodes.STALE) != 0) {
                continue;
            }
            PointMeta meta = catalog.point(snapshot.pointId()).orElse(null);
            if (meta == null || !meta.enabled()) {
                continue;
            }
            if (nowMillis - snapshot.rtsMillis() <= meta.staleTimeoutMillis()) {
                continue;
            }
            Snapshot stale = snapshot.withQuality(snapshot.quality() | QualityCodes.STALE);
            updated.add(stale);
            changesByProject.computeIfAbsent(meta.projectId(), key -> new ArrayList<>())
                    .add(new PointChange(stale.pointId(), stale.value(), stale.tsMillis(), stale.quality(),
                            stale.value(), true));
        }
        if (updated.isEmpty()) {
            return 0;
        }
        snapshots.write(updated);
        changesByProject.forEach(events::publish);
        metrics.staleMarked(updated.size());
        return updated.size();
    }
}
