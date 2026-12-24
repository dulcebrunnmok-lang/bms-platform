package com.bms.ingest.support;

import com.bms.ingest.app.GatewayStatusStore;
import com.bms.ingest.domain.GatewaySnapshot;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 测试用网关状态存储。 */
public class InMemoryGatewayStatusStore implements GatewayStatusStore {

    private final Map<Long, GatewaySnapshot> snapshots = new LinkedHashMap<>();

    @Override
    public void save(GatewaySnapshot snapshot) {
        snapshots.put(snapshot.gatewayId(), snapshot);
    }

    @Override
    public List<GatewaySnapshot> snapshotAll() {
        return List.copyOf(snapshots.values());
    }

    public GatewaySnapshot get(long gatewayId) {
        return snapshots.get(gatewayId);
    }
}
