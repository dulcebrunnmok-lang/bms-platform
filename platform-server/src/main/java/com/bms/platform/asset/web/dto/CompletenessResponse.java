package com.bms.platform.asset.web.dto;

import java.util.List;

/**
 * 完整性检查响应体（对应 contracts/openapi/assets.yaml 的 Completeness）。
 */
public record CompletenessResponse(
        String equipmentId,
        boolean complete,
        List<MissingPoint> missing) {

    /** 缺失点位。 */
    public record MissingPoint(String semanticKey, String valueType, boolean required) {
    }
}
