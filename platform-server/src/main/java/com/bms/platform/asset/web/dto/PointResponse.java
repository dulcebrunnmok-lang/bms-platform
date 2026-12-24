package com.bms.platform.asset.web.dto;

import java.util.List;
import java.util.Map;

/**
 * 点位响应体（对应 contracts/openapi/assets.yaml 的 Point）。
 */
public record PointResponse(
        String id,
        String code,
        String name,
        String equipId,
        String spaceId,
        String sourceType,
        String valueType,
        String fieldDeviceId,
        Map<String, Object> address,
        String expression,
        Map<String, Object> transform,
        String unit,
        Integer precision,
        Double validMin,
        Double validMax,
        Map<String, Object> enumMap,
        String acquireMode,
        Integer pollS,
        Double storeDeadband,
        Integer heartbeatS,
        boolean writable,
        Map<String, Object> writePolicy,
        List<String> markers,
        Map<String, Object> tagValues,
        String semanticKey,
        String brickClass,
        boolean enabled,
        int version) {
}
