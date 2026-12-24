package com.bms.platform.asset.app.view;

import java.util.List;

/**
 * 完整性检查结果（对应 contracts/openapi/assets.yaml 的 Completeness）。
 *
 * <p>missing 列出模板中尚未落地的点位；complete 表示没有任何“必需点位”缺失。
 */
public record CompletenessView(
        long equipmentId,
        boolean complete,
        List<MissingPointView> missing) {

    public CompletenessView {
        missing = List.copyOf(missing);
    }

    /** 缺失点位。 */
    public record MissingPointView(String semanticKey, String valueType, boolean required) {
    }
}
