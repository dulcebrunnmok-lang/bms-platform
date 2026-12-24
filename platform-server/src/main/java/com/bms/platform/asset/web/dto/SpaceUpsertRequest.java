package com.bms.platform.asset.web.dto;

import com.bms.platform.asset.domain.SpaceType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 创建/修改空间请求体（对应 contracts/openapi/assets.yaml 的 SpaceUpsert）。
 */
public record SpaceUpsertRequest(
        @NotNull SpaceType type,
        @NotBlank @Size(max = 64) String code,
        @NotBlank @Size(max = 128) String name,
        String parentId,
        Integer sortNo,
        BigDecimal areaM2,
        @Size(max = 32) String usageType,
        Integer floorNo,
        List<String> markers,
        Map<String, Object> tagValues,
        Integer version) {
}
