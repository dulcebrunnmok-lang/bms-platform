package com.bms.platform.graphic.domain;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 画面内容与图元绑定解析（domain-model 9.4、contracts/schemas/graphic.content.schema.json）。
 *
 * <p>内容结构由 JSON Schema 校验（类型、枚举、pointId / semanticKey 二选一）；
 * 本类补充 Schema 表达不了的规则：图元 id 唯一、同一图元的绑定位置（property）唯一。
 */
public final class GraphicContent {

    public static final String KIND_EQUIP_TEMPLATE = "EQUIP_TEMPLATE";

    public static final String KIND_CUSTOM = "CUSTOM";

    public static final String KIND_FLOOR_PLAN = "FLOOR_PLAN";

    public static final Set<String> KINDS =
            Set.of(KIND_EQUIP_TEMPLATE, KIND_CUSTOM, KIND_FLOOR_PLAN);

    /** 未指定 property 时的默认绑定位置（图元的显示值）。 */
    public static final String DEFAULT_PROPERTY = "value";

    private GraphicContent() {
    }

    /**
     * 解析画面中的全部绑定。
     *
     * @throws IllegalArgumentException 图元 id 重复或同一图元的 property 重复
     */
    public static List<Binding> bindings(Map<String, Object> content) {
        List<Binding> result = new ArrayList<>();
        if (content == null || !(content.get("elements") instanceof List<?> elements)) {
            return result;
        }
        Set<String> elementIds = new HashSet<>();
        Set<String> slots = new HashSet<>();
        for (Object raw : elements) {
            if (!(raw instanceof Map<?, ?> element)) {
                continue;
            }
            String elementId = text(element.get("id"));
            if (elementId == null) {
                throw new IllegalArgumentException("图元缺少 id");
            }
            if (!elementIds.add(elementId)) {
                throw new IllegalArgumentException("图元 id 重复：" + elementId);
            }
            if (!(element.get("bindings") instanceof List<?> bindings)) {
                continue;
            }
            for (Object bindingRaw : bindings) {
                if (!(bindingRaw instanceof Map<?, ?> binding)) {
                    continue;
                }
                Binding parsed = toBinding(elementId, binding);
                if (!slots.add(elementId + "#" + parsed.property())) {
                    throw new IllegalArgumentException(
                            "图元 " + elementId + " 的绑定位置重复：" + parsed.property());
                }
                result.add(parsed);
            }
        }
        return result;
    }

    private static Binding toBinding(String elementId, Map<?, ?> binding) {
        Long pointId = number(binding.get("pointId"));
        String semanticKey = text(binding.get("semanticKey"));
        if ((pointId == null) == (semanticKey == null)) {
            throw new IllegalArgumentException(
                    "图元 " + elementId + " 的绑定必须且只能指定 pointId 或 semanticKey");
        }
        String property = text(binding.get("property"));
        return new Binding(elementId, property == null ? DEFAULT_PROPERTY : property, pointId,
                semanticKey);
    }

    private static Long number(Object raw) {
        if (raw instanceof Number number) {
            return number.longValue();
        }
        if (raw instanceof String text && !text.isBlank()) {
            try {
                return Long.parseLong(text.trim());
            } catch (NumberFormatException ex) {
                return null;
            }
        }
        return null;
    }

    private static String text(Object raw) {
        return raw instanceof String value && !value.isBlank() ? value.trim() : null;
    }

    /**
     * 一条图元绑定。
     *
     * @param elementId   图元 id
     * @param property    绑定位置：value / state / color / visible / rotation / level / flow
     * @param pointId     自定义画面的具体点位
     * @param semanticKey 模板画面的语义键（运行时按设备解析）
     */
    public record Binding(String elementId, String property, Long pointId, String semanticKey) {

        public boolean bySemanticKey() {
            return semanticKey != null;
        }
    }
}
