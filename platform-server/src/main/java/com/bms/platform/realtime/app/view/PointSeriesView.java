package com.bms.platform.realtime.app.view;

import java.util.List;

/**
 * 单条曲线（realtime.yaml 的 TimeSeriesSeries）。
 */
public record PointSeriesView(long pointId, String unit, List<SeriesPointView> data) {
}
