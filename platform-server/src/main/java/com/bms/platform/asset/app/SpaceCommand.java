package com.bms.platform.asset.app;

import com.bms.platform.asset.domain.SpaceType;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 创建/修改空间的入参（对应 contracts/openapi/assets.yaml 的 SpaceUpsert）。
 *
 * @param version 乐观锁版本；创建时为 null
 */
public record SpaceCommand(
        SpaceType type,
        String code,
        String name,
        Long parentId,
        Integer sortNo,
        BigDecimal areaM2,
        String usageType,
        Integer floorNo,
        List<String> markers,
        Map<String, Object> tagValues,
        Integer version) {

    public SpaceCommand {
        markers = markers == null ? null : List.copyOf(markers);
    }
}
