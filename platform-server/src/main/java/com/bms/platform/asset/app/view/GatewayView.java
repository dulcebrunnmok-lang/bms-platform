package com.bms.platform.asset.app.view;

import java.time.OffsetDateTime;

/**
 * 网关视图（contracts/openapi/assets.yaml 的 Gateway）。
 */
public record GatewayView(
        Long id,
        String code,
        String name,
        Long spaceId,
        String certFingerprint,
        long configVersion,
        Long appliedConfigVersion,
        String swVersion,
        OffsetDateTime lastSeenAt,
        boolean enabled,
        int version) {
}
