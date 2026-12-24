package com.bms.platform.timeseries.api;

/**
 * 点位值类型（domain-model.md 7.2）。
 *
 * <p>{@code DIGITAL} 与 {@code ENUM} 都按整数存储，落到同一类超级表，因此对外统一用
 * {@link Family} 表示所属的聚合族，具体表名由 infra 层决定。
 */
public enum PointValueType {

    ANALOG(Family.ANALOG),
    DIGITAL(Family.DIGITAL),
    ENUM(Family.DIGITAL),
    ACCUM(Family.ACCUM);

    /** 聚合族：决定原始超级表与降采样超级表。 */
    public enum Family {
        ANALOG,
        DIGITAL,
        ACCUM
    }

    private final Family family;

    PointValueType(Family family) {
        this.family = family;
    }

    public Family family() {
        return family;
    }
}
