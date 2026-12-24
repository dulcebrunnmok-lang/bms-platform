package com.bms.platform.realtime.web.dto;

import java.util.List;

/**
 * 历史曲线查询结果（realtime.yaml 的 TimeSeriesResult）。
 */
public record TimeSeriesQueryResponse(String resolution, List<TimeSeriesSeriesResponse> series) {
}
