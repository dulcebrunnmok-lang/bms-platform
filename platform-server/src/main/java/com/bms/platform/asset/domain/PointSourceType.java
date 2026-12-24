package com.bms.platform.asset.domain;

/**
 * 点位来源（domain-model 7.1）。
 */
public enum PointSourceType {

    /** 现场采集。 */
    FIELD,

    /** 计算点。 */
    VIRTUAL,

    /** 人工录入。 */
    MANUAL,

    /** 外部数据（如气象）。 */
    EXTERNAL
}
