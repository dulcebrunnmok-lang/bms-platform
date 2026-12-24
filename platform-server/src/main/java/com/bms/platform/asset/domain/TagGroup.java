package com.bms.platform.asset.domain;

/**
 * 标签分组与语义键排序（domain-model 3.3、3.5）。
 *
 * <p>semantic_key 的固定顺序为：位置 → 介质 → 物理量 → 修饰 → 功能，
 * 设备标签与自定义标签排在最后。
 */
public enum TagGroup {

    POSITION(1),
    SUBSTANCE(2),
    QUANTITY(3),
    MODIFIER(4),
    FUNCTION(5),
    EQUIP(6),
    CUSTOM(7);

    private final int order;

    TagGroup(int order) {
        this.order = order;
    }

    public int order() {
        return order;
    }

    /** 数据库中的字符串编码转枚举；未知分组按自定义处理。 */
    public static TagGroup fromCode(String code) {
        if (code == null) {
            return CUSTOM;
        }
        for (TagGroup group : values()) {
            if (group.name().equalsIgnoreCase(code.trim())) {
                return group;
            }
        }
        return CUSTOM;
    }
}
