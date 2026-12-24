package com.bms.platform.asset.app.view;

import java.util.List;

/**
 * 标签定义视图（对应 contracts/openapi/assets.yaml 的 TagDef）。
 */
public record TagDefView(
        String name,
        String kind,
        String tagGroup,
        List<String> appliesTo,
        String labelZh) {
}
