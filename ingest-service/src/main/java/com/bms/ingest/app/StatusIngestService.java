package com.bms.ingest.app;

import com.bms.ingest.domain.GatewayRef;
import com.bms.ingest.domain.GatewaySnapshot;
import com.bms.ingest.domain.GatewayStatus;
import com.bms.ingest.domain.ParsedTopic;
import com.bms.ingest.domain.StatusMessage;
import java.time.Clock;
import java.util.List;
import java.util.Optional;

/**
 * 网关状态接入（mqtt-protocol.md 5，domain-model 第 11 节的 {@code rt:gw:{gatewayId}}）。
 *
 * <p>状态消息同时服务于 M12 运维总览与“网关离线抑制其下点位通讯告警”（M07）。
 * 平台判定离线有两种来源：收到 OFFLINE（含遗嘱）或心跳超时（由 {@link GatewayOfflineScanner} 处理）。
 */
public class StatusIngestService {

    private final PointCatalog catalog;
    private final GatewayStatusStore store;
    private final Clock clock;

    public StatusIngestService(PointCatalog catalog, GatewayStatusStore store, Clock clock) {
        this.catalog = catalog;
        this.store = store;
        this.clock = clock;
    }

    /**
     * 处理一条 status 消息。
     *
     * @return 网关存在并已写入状态时返回 true
     */
    public boolean ingest(ParsedTopic topic, StatusMessage message) {
        Optional<GatewayRef> gatewayOpt = catalog.gateway(topic.projectCode(), topic.gatewayCode());
        if (gatewayOpt.isEmpty()) {
            return false;
        }
        GatewayRef gateway = gatewayOpt.get();
        GatewayStatus status = message.status();
        List<com.bms.ingest.domain.ChannelStatus> channels =
                status.channels() == null ? List.of() : status.channels();
        store.save(new GatewaySnapshot(gateway.id(), status.state(), status.reason(), clock.millis(),
                status.appliedCfgVer(), status.swVer(), status.clockOffsetMs(), status.uptimeS(),
                status.cpuPct(), status.memPct(), status.diskPct(), status.backlog(), channels));
        return true;
    }
}
