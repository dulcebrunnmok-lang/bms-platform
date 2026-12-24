package com.bms.platform.asset.web.dto;

import java.util.Map;

/**
 * 通道响应体（contracts/openapi/assets.yaml 的 Channel）。
 */
public record ChannelResponse(
        String id,
        String gatewayId,
        String name,
        String protocol,
        Map<String, Object> params,
        boolean enabled) {
}
