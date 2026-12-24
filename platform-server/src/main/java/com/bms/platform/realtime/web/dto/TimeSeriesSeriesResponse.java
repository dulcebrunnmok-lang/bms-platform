package com.bms.platform.realtime.web.dto;

import java.util.List;

/**
 * 单条曲线（realtime.yaml 的 TimeSeriesSeries）。
 */
public record TimeSeriesSeriesResponse(String pointId, String unit, List<SeriesPointResponse> data) {
}
