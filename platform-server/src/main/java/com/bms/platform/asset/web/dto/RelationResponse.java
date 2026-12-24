package com.bms.platform.asset.web.dto;

/**
 * 语义关系响应体（对应 contracts/openapi/assets.yaml 的 Relation）。
 */
public record RelationResponse(
        String id,
        String srcKind,
        String srcId,
        String relType,
        String dstKind,
        String dstId) {
}
