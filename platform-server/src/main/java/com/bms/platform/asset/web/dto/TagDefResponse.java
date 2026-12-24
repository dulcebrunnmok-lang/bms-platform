package com.bms.platform.asset.web.dto;

import java.util.List;

/**
 * 标签定义响应体（对应 contracts/openapi/assets.yaml 的 TagDef）。
 */
public record TagDefResponse(
        String name,
        String kind,
        String tagGroup,
        List<String> appliesTo,
        String labelZh) {
}
