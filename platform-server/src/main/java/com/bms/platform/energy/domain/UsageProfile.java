package com.bms.platform.energy.domain;

import java.util.List;

/**
 * 缺失时段的用量权重来源（energy-calculation.md 5.1）。
 */
@FunctionalInterface
public interface UsageProfile {

    /**
     * 返回每个缺失小时的历史权重，顺序与 {@code hourStarts} 一致。
     *
     * @return 历史数据不足、无法给出可信权重时返回 {@code null}（由调用方改为平均分配）
     */
    double[] weights(List<Long> hourStarts);
}
