package com.bms.platform.asset.app.view;

/**
 * 单位字典视图（对应 contracts/openapi/assets.yaml 的 UnitDef）。
 */
public record UnitDefView(
        String code,
        String symbol,
        String quantity,
        Double siFactor,
        Double siOffset) {
}
