package com.bms.platform.realtime.app;

import com.bms.platform.realtime.app.view.RealtimeValueView;
import com.bms.platform.realtime.domain.Snapshot;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * 实时值查询（realtime.yaml 的 POST /rt/values）：批量 MGET 读取 Redis 快照。
 *
 * <p>返回顺序与请求顺序无关（按 pointId 升序），读取不到快照的点位不返回。
 */
@Service
public class RealtimeValueService {

    private final RealtimeAccessGuard accessGuard;

    private final RealtimeSnapshotReader snapshotReader;

    public RealtimeValueService(RealtimeAccessGuard accessGuard, RealtimeSnapshotReader snapshotReader) {
        this.accessGuard = accessGuard;
        this.snapshotReader = snapshotReader;
    }

    public List<RealtimeValueView> read(long projectId, List<Long> pointIds) {
        List<Long> accessibleIds = accessGuard.accessiblePoints(projectId, pointIds).stream()
                .map(point -> point.id())
                .toList();
        if (accessibleIds.isEmpty()) {
            return List.of();
        }
        return snapshotReader.read(accessibleIds).values().stream()
                .sorted(Comparator.comparingLong(Snapshot::pointId))
                .map(snapshot -> new RealtimeValueView(snapshot.pointId(), snapshot.tsMillis(),
                        snapshot.value(), snapshot.quality()))
                .toList();
    }
}
