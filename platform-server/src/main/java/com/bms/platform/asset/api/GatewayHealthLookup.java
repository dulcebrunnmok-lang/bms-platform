package com.bms.platform.asset.api;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 网关运维信息（M12）：配置版本、软件版本与最近心跳时间；点位数量用于采集质量统计。
 */
public interface GatewayHealthLookup {

    List<GatewayHealth> list(long projectId);

    /** 网关 ID → 点位数量（仅统计未删除点位）。 */
    Map<Long, Long> pointCountsByGateway(long projectId, Collection<Long> gatewayIds);

    /** 指定网关下未删除点位的 ID（采集质量按网关过滤）。 */
    List<Long> pointIdsOfGateway(long projectId, long gatewayId);

    record GatewayHealth(long id, String code, String name, boolean enabled, Long configVersion,
            Long appliedConfigVersion, String swVersion, OffsetDateTime lastSeenAt) {
    }
}
