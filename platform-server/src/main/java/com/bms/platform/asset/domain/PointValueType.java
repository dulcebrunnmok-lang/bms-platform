package com.bms.platform.asset.domain;

/**
 * 点位值类型（domain-model 7.1、7.2）。创建后不可修改（不变量 1）。
 */
public enum PointValueType {

    ANALOG,
    DIGITAL,
    ENUM,
    ACCUM
}
