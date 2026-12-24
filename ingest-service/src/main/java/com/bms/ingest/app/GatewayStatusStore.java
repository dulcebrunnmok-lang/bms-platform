package com.bms.ingest.app;

import com.bms.ingest.domain.GatewaySnapshot;
import java.util.List;

/**
 * 网关状态存储（domain-model 第 11 节）：Redis 哈希 {@code rt:gw:{gatewayId}}。
 */
public interface GatewayStatusStore {

    void save(GatewaySnapshot snapshot);

    /** 扫描全部网关状态，供离线判定与 M12 状态总览使用。 */
    List<GatewaySnapshot> snapshotAll();
}
