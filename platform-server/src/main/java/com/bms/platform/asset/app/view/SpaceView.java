package com.bms.platform.asset.app.view;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 空间视图（对应 contracts/openapi/assets.yaml 的 Space）。
 *
 * <p>枚举按字符串输出（api-design.md 1：枚举使用大写字符串）；ID 由 web 层转为字符串。
 */
public record SpaceView(
        long id,
        Long parentId,
        String type,
        String code,
        String name,
        String path,
        int depth,
        Integer sortNo,
        BigDecimal areaM2,
        String usageType,
        Integer floorNo,
        List<String> markers,
        Map<String, Object> tagValues,
        Map<String, Object> geometry,
        int version) {
}
