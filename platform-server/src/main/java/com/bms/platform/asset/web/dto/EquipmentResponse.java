package com.bms.platform.asset.web.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 设备响应体（对应 contracts/openapi/assets.yaml 的 Equipment）。
 */
public record EquipmentResponse(
        String id,
        String code,
        String name,
        String equipType,
        String templateId,
        String spaceId,
        String parentId,
        String vendor,
        String model,
        String serialNo,
        BigDecimal ratedPowerKw,
        LocalDate installDate,
        BigDecimal planX,
        BigDecimal planY,
        List<String> markers,
        String brickClass,
        int version) {
}
