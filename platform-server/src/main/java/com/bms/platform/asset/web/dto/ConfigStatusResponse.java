package com.bms.platform.asset.web.dto;

import java.time.OffsetDateTime;

/**
 * 配置版本状态响应体（contracts/openapi/assets.yaml 的 ConfigStatus）。
 */
public record ConfigStatusResponse(
        String gatewayId,
        long configVersion,
        Long appliedConfigVersion,
        boolean consistent,
        OffsetDateTime lastAppliedAt) {
}
