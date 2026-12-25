package com.bms.platform.energy.domain;

/**
 * 计算过程中发现的数据质量异常（energy-calculation.md 第 3 节）。
 *
 * @param kind          异常类型编码
 * @param hourStartMillis 发生异常的小时起点
 * @param detail        相关读数差值等细节
 */
public record DataAnomaly(String kind, long hourStartMillis, double detail) {

    public static final String READ_BACKWARDS = "READ_BACKWARDS";

    public static final String JUMP = "JUMP";

    public static final String GAP_TOO_LONG = "GAP_TOO_LONG";

    public static final String VIRTUAL_NEGATIVE = "VIRTUAL_NEGATIVE";
}
