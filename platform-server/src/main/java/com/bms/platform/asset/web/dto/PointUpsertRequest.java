package com.bms.platform.asset.web.dto;

import com.bms.platform.asset.domain.AcquireMode;
import com.bms.platform.asset.domain.PointSourceType;
import com.bms.platform.asset.domain.PointValueType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;

/**
 * 创建/修改点位请求体（对应 contracts/openapi/assets.yaml 的 PointUpsert）。
 *
 * <p>valueType 创建后不可修改（领域不变量 1），更新时仍需传入原值。
 */
public record PointUpsertRequest(
        @NotBlank @Size(max = 96) String code,
        @NotBlank @Size(max = 128) String name,
        String equipId,
        String spaceId,
        @NotNull PointSourceType sourceType,
        @NotNull PointValueType valueType,
        String fieldDeviceId,
        Map<String, Object> address,
        @Size(max = 512) String expression,
        Map<String, Object> transform,
        @Size(max = 16) String unit,
        @Min(0) @Max(10) Integer precision,
        Double validMin,
        Double validMax,
        Map<String, Object> enumMap,
        AcquireMode acquireMode,
        @Min(1) Integer pollS,
        Double storeDeadband,
        @Min(0) Integer heartbeatS,
        Boolean writable,
        Map<String, Object> writePolicy,
        List<String> markers,
        Map<String, Object> tagValues,
        Boolean enabled,
        Integer version) {
}
