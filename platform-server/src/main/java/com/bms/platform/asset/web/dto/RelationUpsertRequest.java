package com.bms.platform.asset.web.dto;

import com.bms.platform.asset.domain.EntityKind;
import com.bms.platform.asset.domain.RelationType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 创建语义关系请求体（对应 contracts/openapi/assets.yaml 的 RelationUpsert）。
 */
public record RelationUpsertRequest(
        @NotNull EntityKind srcKind,
        @NotBlank String srcId,
        @NotNull RelationType relType,
        @NotNull EntityKind dstKind,
        @NotBlank String dstId) {
}
