package com.bms.platform.asset.app.view;

import java.util.List;
import java.util.Map;

/**
 * 设备模板视图（对应 contracts/openapi/assets.yaml 的 EquipTemplate）。
 */
public record EquipTemplateView(
        long id,
        String equipType,
        String name,
        List<String> markers,
        List<Map<String, Object>> pointSpecs,
        int version) {
}
