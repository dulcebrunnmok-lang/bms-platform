package com.bms.ingest.support;

import com.bms.ingest.app.SnapshotStore;
import com.bms.ingest.domain.Snapshot;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 测试用快照存储：内存 Map，scan 返回全部。 */
public class InMemorySnapshotStore implements SnapshotStore {

    private final Map<Long, Snapshot> snapshots = new LinkedHashMap<>();

    @Override
    public Map<Long, Snapshot> read(List<Long> pointIds) {
        Map<Long, Snapshot> result = new LinkedHashMap<>();
        for (Long pointId : pointIds) {
            Snapshot snapshot = snapshots.get(pointId);
            if (snapshot != null) {
                result.put(pointId, snapshot);
            }
        }
        return result;
    }

    @Override
    public void write(List<Snapshot> values) {
        for (Snapshot snapshot : values) {
            snapshots.put(snapshot.pointId(), snapshot);
        }
    }

    @Override
    public List<Snapshot> scan(int limit) {
        return snapshots.values().stream().limit(limit).toList();
    }

    public Snapshot get(long pointId) {
        return snapshots.get(pointId);
    }
}
