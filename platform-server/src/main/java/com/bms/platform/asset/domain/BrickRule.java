package com.bms.platform.asset.domain;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Brick 映射规则（domain-model 3.6 的 brick_mapping，示例见 3.5）。
 *
 * <p>匹配规则：requiredMarkers 必须全部具备；equipType 为空表示不限设备类型。
 * 多条命中时取“必需标签最多、优先级最高”的一条，再按类名保证稳定。
 *
 * @param requiredMarkers 必须同时具备的标签
 * @param equipType       限定设备类型，可为 null
 * @param brickClass      Brick 类名
 * @param priority        优先级，越大越优先
 */
public record BrickRule(String[] requiredMarkers, String equipType, String brickClass, int priority) {

    public BrickRule {
        requiredMarkers = requiredMarkers == null ? new String[0] : requiredMarkers.clone();
    }

    /** 规则是否命中给定的标签集合与设备类型。 */
    public boolean matches(List<String> markers, String equipTypeOfEntity) {
        if (brickClass == null || brickClass.isBlank()) {
            return false;
        }
        if (equipType != null && !equipType.equalsIgnoreCase(equipTypeOfEntity == null ? "" : equipTypeOfEntity)) {
            return false;
        }
        if (requiredMarkers.length == 0) {
            return true;
        }
        if (markers == null) {
            return false;
        }
        return markers.containsAll(Arrays.asList(requiredMarkers));
    }

    /** 从规则集合中挑选最合适的 Brick 类。 */
    public static Optional<String> resolve(List<BrickRule> rules, List<String> markers, String equipType) {
        if (rules == null || rules.isEmpty()) {
            return Optional.empty();
        }
        return rules.stream()
                .filter(rule -> rule.matches(markers, equipType))
                .max((left, right) -> {
                    int byCount = Integer.compare(left.requiredMarkers().length, right.requiredMarkers().length);
                    if (byCount != 0) {
                        return byCount;
                    }
                    return Integer.compare(left.priority(), right.priority());
                })
                .map(BrickRule::brickClass);
    }
}
