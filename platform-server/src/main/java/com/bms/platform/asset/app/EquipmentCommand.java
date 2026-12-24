package com.bms.platform.asset.app;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 创建/修改设备的入参（对应 contracts/openapi/assets.yaml 的 EquipmentUpsert）。
 *
 * @param version 乐观锁版本；创建时为 null
 */
public record EquipmentCommand(
        String code,
        String name,
        String equipType,
        Long templateId,
        Long spaceId,
        Long parentId,
        String vendor,
        String model,
        String serialNo,
        BigDecimal ratedPowerKw,
        LocalDate installDate,
        BigDecimal planX,
        BigDecimal planY,
        List<String> markers,
        Map<String, Object> tagValues,
        Integer version) {

    public EquipmentCommand {
        markers = markers == null ? null : List.copyOf(markers);
    }
}
