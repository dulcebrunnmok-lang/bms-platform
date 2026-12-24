package com.bms.platform.asset.web.dto;

/**
 * 单位字典响应体（对应 contracts/openapi/assets.yaml 的 UnitDef）。
 */
public record UnitDefResponse(
        String code,
        String symbol,
        String quantity,
        Double siFactor,
        Double siOffset) {
}
