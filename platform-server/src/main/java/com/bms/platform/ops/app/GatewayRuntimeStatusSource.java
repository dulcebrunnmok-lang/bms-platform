package com.bms.platform.ops.app;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/** 网关心跳运行时状态（M04 写入 Redis {@code rt:gw:{id}}）。 */
public interface GatewayRuntimeStatusSource {

    GatewayRuntimeStatus current(long gatewayId);

    /**
     * @param online              是否在线
     * @param clockOffsetMs       时钟偏差（毫秒）
     * @param backlog             本地积压点数
     * @param swVersion           网关软件版本
     * @param appliedConfigVersion 已生效配置版本
     * @param channels            通道状态
     * @param heartbeatAt         最近心跳时间
     */
    record GatewayRuntimeStatus(boolean online, Long clockOffsetMs, Integer backlog, String swVersion,
            Long appliedConfigVersion, List<Map<String, Object>> channels, OffsetDateTime heartbeatAt) {
    }
}
