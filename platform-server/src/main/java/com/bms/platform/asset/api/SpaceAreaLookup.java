package com.bms.platform.asset.api;

import java.math.BigDecimal;

/**
 * 空间面积查询（M08 能耗指标使用，energy-calculation.md 8.3）。
 *
 * <p>空间是单表树：楼层和房间都可能配置面积，建筑面积只统计叶子空间，避免重复计算。
 */
public interface SpaceAreaLookup {

    /** 某空间的面积；空间不存在或未配置时返回 {@code null}。 */
    BigDecimal areaOf(long projectId, long spaceId);

    /** 项目建筑面积：所有叶子空间面积之和；没有任何面积配置时返回 {@code null}。 */
    BigDecimal totalArea(long projectId);
}
