package com.bms.platform.realtime.app.view;

import java.util.List;

/**
 * 历史曲线查询结果（realtime.yaml 的 TimeSeriesResult）。
 *
 * @param resolution 实际使用的精度字面量（RAW / 1m / 15m / 1h / 1d）
 */
public record TimeSeriesResultView(String resolution, List<PointSeriesView> series) {

    /** 所有曲线的数据点总数（导出的行数）。 */
    public int totalPoints() {
        return series.stream().mapToInt(item -> item.data().size()).sum();
    }
}
