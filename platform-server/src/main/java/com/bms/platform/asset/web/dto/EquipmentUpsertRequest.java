package com.bms.platform.asset.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 创建/修改设备请求体（对应 contracts/openapi/assets.yaml 的 EquipmentUpsert）。
 */
public record EquipmentUpsertRequest(
        @NotBlank @Size(max = 64) String code,
        @NotBlank @Size(max = 128) String name,
        @NotBlank @Size(max = 32) String equipType,
        String templateId,
        @NotBlank String spaceId,
        String parentId,
        @Size(max = 64) String vendor,
        @Size(max = 64) String model,
        @Size(max = 64) String serialNo,
        BigDecimal ratedPowerKw,
        LocalDate installDate,
        BigDecimal planX,
        BigDecimal planY,
        List<String> markers,
        Map<String, Object> tagValues,
        Integer version) {
}
