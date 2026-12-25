package com.bms.platform.ops.app;

import com.bms.platform.asset.api.GatewayHealthLookup;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/** 网关状态总览（M12）：资产配置版本 + Redis 心跳运行时状态。 */
@Service
public class OpsGatewayService {

    private final GatewayHealthLookup gatewayHealthLookup;

    private final GatewayRuntimeStatusSource runtimeStatusSource;

    public OpsGatewayService(GatewayHealthLookup gatewayHealthLookup,
            GatewayRuntimeStatusSource runtimeStatusSource) {
        this.gatewayHealthLookup = gatewayHealthLookup;
        this.runtimeStatusSource = runtimeStatusSource;
    }

    public List<GatewayStatus> list(long projectId, Boolean online) {
        return gatewayHealthLookup.list(projectId).stream()
                .map(health -> {
                    GatewayRuntimeStatusSource.GatewayRuntimeStatus runtime =
                            runtimeStatusSource.current(health.id());
                    OffsetDateTime lastSeen = runtime.heartbeatAt() != null ? runtime.heartbeatAt()
                            : health.lastSeenAt();
                    Long applied = runtime.appliedConfigVersion() != null
                            ? runtime.appliedConfigVersion() : health.appliedConfigVersion();
                    return new GatewayStatus(health.id(), health.code(), health.name(), runtime.online(),
                            lastSeen, applied, health.configVersion(), runtime.clockOffsetMs(),
                            runtime.backlog(), runtime.channels());
                })
                .filter(status -> online == null || status.online() == online)
                .toList();
    }

    public long count(long projectId) {
        return gatewayHealthLookup.list(projectId).size();
    }

    /**
     * @param appliedConfigVersion 已生效配置版本（Redis 心跳优先）
     * @param configVersion        平台期望配置版本
     */
    public record GatewayStatus(long gatewayId, String code, String name, boolean online,
            OffsetDateTime lastSeenAt, Long appliedConfigVersion, Long configVersion,
            Long clockOffsetMs, Integer backlog, List<Map<String, Object>> channels) {
    }
}
