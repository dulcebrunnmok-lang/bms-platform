package com.bms.platform.asset.domain;

/**
 * 空间类型与层级约束（domain-model 4.3）：
 * {@code SITE → BUILDING → FLOOR → ZONE / ROOM}，ZONE 下可以继续嵌套 ZONE 或 ROOM。
 */
public enum SpaceType {

    SITE,
    BUILDING,
    FLOOR,
    ZONE,
    ROOM;

    /** 根节点只能是园区（SITE）。 */
    public boolean canBeRoot() {
        return this == SITE;
    }

    /** 本类型是否可以包含指定子类型。 */
    public boolean canContain(SpaceType child) {
        if (child == null) {
            return false;
        }
        return switch (this) {
            case SITE -> child == BUILDING;
            case BUILDING -> child == FLOOR;
            case FLOOR -> child == ZONE || child == ROOM;
            case ZONE -> child == ZONE || child == ROOM;
            case ROOM -> false;
        };
    }
}
