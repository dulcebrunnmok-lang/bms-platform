package com.bms.platform.asset.web.dto;

import java.time.OffsetDateTime;

/**
 * 网关响应体（contracts/openapi/assets.yaml 的 Gateway）。
 */
public record GatewayResponse(
        String id,
        String code,
        String name,
        String spaceId,
        String certFingerprint,
        long configVersion,
        Long appliedConfigVersion,
        String swVersion,
        OffsetDateTime lastSeenAt,
        boolean enabled,
        int version) {
}
