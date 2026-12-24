package com.bms.platform.asset.app.view;

import com.bms.platform.asset.domain.EntityKind;
import com.bms.platform.asset.domain.RelationType;

/**
 * 语义关系视图（对应 contracts/openapi/assets.yaml 的 Relation）。
 */
public record RelationView(
        long id,
        EntityKind srcKind,
        long srcId,
        RelationType relType,
        EntityKind dstKind,
        long dstId) {
}
