package com.bms.platform.asset.app.view;

import java.util.Map;

/**
 * 通道视图（contracts/openapi/assets.yaml 的 Channel）。
 */
public record ChannelView(
        Long id,
        Long gatewayId,
        String name,
        String protocol,
        Map<String, Object> params,
        boolean enabled) {
}
