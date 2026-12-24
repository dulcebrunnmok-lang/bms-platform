package com.bms.platform.asset.web.dto;

import java.util.List;
import java.util.Map;

/**
 * 设备模板响应体（对应 contracts/openapi/assets.yaml 的 EquipTemplate）。
 */
public record EquipTemplateResponse(
        String id,
        String equipType,
        String name,
        List<String> markers,
        List<Map<String, Object>> pointSpecs,
        int version) {
}
