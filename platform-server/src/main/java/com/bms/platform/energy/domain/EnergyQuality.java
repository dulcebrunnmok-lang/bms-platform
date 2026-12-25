package com.bms.platform.energy.domain;

/**
 * 能耗数据质量等级（energy-calculation.md 第 7 节），存储为字符串编码。
 *
 * <p>顺序即“差”的程度：虚拟表与维度汇总取最差的一个。
 */
public enum EnergyQuality {

    COMPLETE,
    ESTIMATED,
    MANUAL,
    INCOMPLETE;

    /** 取更差的一个。 */
    public static EnergyQuality worst(EnergyQuality left, EnergyQuality right) {
        if (left == null) {
            return right;
        }
        if (right == null) {
            return left;
        }
        return left.ordinal() >= right.ordinal() ? left : right;
    }
}
