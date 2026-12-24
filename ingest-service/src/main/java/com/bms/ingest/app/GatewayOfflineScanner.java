package com.bms.ingest.app;

import com.bms.ingest.domain.GatewaySnapshot;

/**
 * 网关离线判定（mqtt-protocol.md 5.2：90 秒内未收到任何心跳即判定离线）。
 *
 * <p>遗嘱消息只能覆盖“连接异常断开”的情况；网关整机断电、网络黑洞时不会发出遗嘱，
 * 因此必须由平台按心跳超时兜底。
 */
public class GatewayOfflineScanner {

    private final GatewayStatusStore store;
    private final IngestMetrics metrics;

    public GatewayOfflineScanner(GatewayStatusStore store, IngestMetrics metrics) {
        this.store = store;
        this.metrics = metrics;
    }

    /**
     * 扫描一轮。
     *
     * @return 本轮判定为离线的网关数量
     */
    public int scan(long nowMillis, long timeoutMillis) {
        int offline = 0;
        for (GatewaySnapshot snapshot : store.snapshotAll()) {
            if (!snapshot.online() || nowMillis - snapshot.lastSeenMillis() <= timeoutMillis) {
                continue;
            }
            store.save(snapshot.timedOut());
            offline++;
        }
        metrics.gatewayOffline(offline);
        return offline;
    }
}
