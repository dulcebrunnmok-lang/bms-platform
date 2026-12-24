package com.bms.platform.asset.app.view;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 设备视图（对应 contracts/openapi/assets.yaml 的 Equipment）。
 */
public record EquipmentView(
        long id,
        String code,
        String name,
        String equipType,
        Long templateId,
        long spaceId,
        Long parentId,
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
