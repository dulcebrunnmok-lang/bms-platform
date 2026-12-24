package com.bms.platform.asset.domain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 语义键计算（domain-model 3.5）：按“位置 → 介质 → 物理量 → 修饰 → 功能”固定顺序，
 * 同组内按标签名升序，用 {@code -} 连接。
 *
 * <p>示例：{@code supply, air, temp, sensor} → {@code supply-air-temp-sensor}。
 */
public final class TagSemantics {

    private TagSemantics() {
    }

    /**
     * @param markers 点位/设备标签
     * @param groups  标签名 → 分组（来自 tag_def；未登记的标签按自定义分组处理）
     * @return 语义键；没有标签时返回 null
     */
    public static String semanticKey(List<String> markers, Map<String, TagGroup> groups) {
        if (markers == null || markers.isEmpty()) {
            return null;
        }
        Set<String> unique = new LinkedHashSet<>();
        for (String marker : markers) {
            if (marker != null && !marker.isBlank()) {
                unique.add(marker.trim());
            }
        }
        if (unique.isEmpty()) {
            return null;
        }
        List<String> ordered = new ArrayList<>(unique);
        ordered.sort(Comparator
                .comparingInt((String marker) -> groupOf(marker, groups).order())
                .thenComparing(Comparator.naturalOrder()));
        return String.join("-", ordered);
    }

    private static TagGroup groupOf(String marker, Map<String, TagGroup> groups) {
        TagGroup group = groups.get(marker);
        return group == null ? TagGroup.CUSTOM : group;
    }
}
