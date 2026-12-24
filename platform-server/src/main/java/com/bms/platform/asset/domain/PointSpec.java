package com.bms.platform.asset.domain;

import com.bms.platform.asset.api.AssetErrorCode;
import com.bms.platform.shared.error.BizException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 模板期望点位（domain-model 3.6、contracts/schemas/equip_template.point_specs.schema.json）。
 */
public record PointSpec(
        String semanticKey,
        PointValueType valueType,
        String unit,
        boolean required,
        boolean writable,
        String displayName,
        Integer precision,
        Map<String, Object> enumMap) {

    private static final Pattern SEMANTIC_KEY = Pattern.compile("^[a-z0-9]+(-[a-z0-9]+)*$");

    /** 从 JSONB 原始结构解析并校验。 */
    public static PointSpec from(Map<String, Object> raw) {
        if (raw == null) {
            throw new BizException(AssetErrorCode.TEMPLATE_INVALID, "点位清单存在空项");
        }
        Object key = raw.get("semanticKey");
        if (!(key instanceof String semanticKey) || !SEMANTIC_KEY.matcher(semanticKey).matches()) {
            throw new BizException(AssetErrorCode.TEMPLATE_INVALID, "semanticKey 不合法：" + key);
        }
        PointValueType valueType;
        try {
            valueType = PointValueType.valueOf(String.valueOf(raw.get("valueType")));
        } catch (IllegalArgumentException ex) {
            throw new BizException(AssetErrorCode.TEMPLATE_INVALID, "valueType 不合法：" + raw.get("valueType"));
        }
        Object required = raw.get("required");
        Object writable = raw.get("writable");
        return new PointSpec(
                semanticKey,
                valueType,
                raw.get("unit") == null ? null : String.valueOf(raw.get("unit")),
                Boolean.TRUE.equals(required),
                Boolean.TRUE.equals(writable),
                raw.get("displayName") == null ? null : String.valueOf(raw.get("displayName")),
                raw.get("precision") instanceof Number number ? number.intValue() : null,
                castMap(raw.get("enumMap")));
    }

    /** semantic_key 拆成标签，用于生成点位。 */
    public List<String> markers() {
        return Arrays.asList(semanticKey.split("-"));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Object value) {
        return value instanceof Map<?, ?> map ? (Map<String, Object>) map : null;
    }
}
