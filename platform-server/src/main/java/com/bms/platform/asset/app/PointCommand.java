package com.bms.platform.asset.app;

import com.bms.platform.asset.domain.AcquireMode;
import com.bms.platform.asset.domain.PointSourceType;
import com.bms.platform.asset.domain.PointValueType;
import java.util.List;
import java.util.Map;

/**
 * 创建/修改点位的入参（对应 contracts/openapi/assets.yaml 的 PointUpsert）。
 *
 * @param version 乐观锁版本；创建时为 null
 */
public record PointCommand(
        String code,
        String name,
        Long equipId,
        Long spaceId,
        PointSourceType sourceType,
        PointValueType valueType,
        Long fieldDeviceId,
        Map<String, Object> address,
        String expression,
        Map<String, Object> transform,
        String unit,
        Integer precision,
        Double validMin,
        Double validMax,
        Map<String, Object> enumMap,
        AcquireMode acquireMode,
        Integer pollS,
        Double storeDeadband,
        Integer heartbeatS,
        Boolean writable,
        Map<String, Object> writePolicy,
        List<String> markers,
        Map<String, Object> tagValues,
        Boolean enabled,
        Integer version) {

    public PointCommand {
        markers = markers == null ? null : List.copyOf(markers);
    }
}
