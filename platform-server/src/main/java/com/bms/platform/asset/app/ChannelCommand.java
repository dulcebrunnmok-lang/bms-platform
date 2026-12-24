package com.bms.platform.asset.app;

import com.bms.platform.asset.domain.ChannelProtocol;
import java.util.Map;

/**
 * 通道创建/修改命令（contracts/openapi/assets.yaml 的 ChannelUpsert）。
 */
public record ChannelCommand(
        Long gatewayId,
        String name,
        ChannelProtocol protocol,
        Map<String, Object> params,
        Boolean enabled) {
}
