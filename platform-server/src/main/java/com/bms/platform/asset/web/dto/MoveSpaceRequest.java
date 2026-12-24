package com.bms.platform.asset.web.dto;

/**
 * 移动空间请求体（对应 contracts/openapi/assets.yaml 的 POST /spaces/{id}:move）。
 */
public record MoveSpaceRequest(String newParentId, Integer sortNo) {
}
