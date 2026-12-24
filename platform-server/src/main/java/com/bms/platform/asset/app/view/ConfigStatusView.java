package com.bms.platform.asset.app.view;

import java.time.OffsetDateTime;

/**
 * 配置版本状态（contracts/openapi/assets.yaml 的 ConfigStatus）。
 */
public record ConfigStatusView(
        Long gatewayId,
        long configVersion,
        Long appliedConfigVersion,
        boolean consistent,
        OffsetDateTime lastAppliedAt) {
}
