package com.bms.platform.realtime.web.dto;

import com.fasterxml.jackson.annotation.JsonFormat;

/**
 * 曲线数据点（realtime.yaml 的 {@code [ts, value, quality]}）。
 */
@JsonFormat(shape = JsonFormat.Shape.ARRAY)
public record SeriesPointResponse(long ts, double value, int quality) {
}
