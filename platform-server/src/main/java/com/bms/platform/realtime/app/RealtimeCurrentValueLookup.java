package com.bms.platform.realtime.app;

import com.bms.platform.realtime.api.CurrentValue;
import com.bms.platform.realtime.api.CurrentValueLookup;
import com.bms.platform.realtime.domain.Snapshot;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * {@link CurrentValueLookup} 实现：直接读取 Redis 快照，不做数据权限过滤。
 *
 * <p>调用方（M06 控制校验）已对目标点位做过项目与数据权限校验；互锁引用的点位来自
 * 同一项目的写策略配置，不涉及跨项目数据。
 */
@Service
public class RealtimeCurrentValueLookup implements CurrentValueLookup {

    private final RealtimeSnapshotReader snapshotReader;

    public RealtimeCurrentValueLookup(RealtimeSnapshotReader snapshotReader) {
        this.snapshotReader = snapshotReader;
    }

    @Override
    public Map<Long, CurrentValue> read(Collection<Long> pointIds) {
        if (pointIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, Snapshot> snapshots = snapshotReader.read(pointIds);
        Map<Long, CurrentValue> values = new LinkedHashMap<>(snapshots.size() * 2);
        List<Long> ids = new ArrayList<>(pointIds);
        for (Long pointId : ids) {
            Snapshot snapshot = snapshots.get(pointId);
            if (snapshot != null) {
                values.put(pointId, new CurrentValue(snapshot.pointId(), snapshot.value(), snapshot.quality(),
                        snapshot.tsMillis()));
            }
        }
        return values;
    }
}
