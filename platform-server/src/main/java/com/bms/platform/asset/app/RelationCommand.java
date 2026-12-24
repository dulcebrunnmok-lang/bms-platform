package com.bms.platform.asset.app;

import com.bms.platform.asset.domain.EntityKind;
import com.bms.platform.asset.domain.RelationType;

/**
 * 创建语义关系的入参（对应 contracts/openapi/assets.yaml 的 RelationUpsert）。
 */
public record RelationCommand(
        EntityKind srcKind,
        long srcId,
        RelationType relType,
        EntityKind dstKind,
        long dstId) {
}
