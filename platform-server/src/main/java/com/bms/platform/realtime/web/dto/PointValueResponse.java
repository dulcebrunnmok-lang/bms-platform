package com.bms.platform.realtime.web.dto;

import com.fasterxml.jackson.annotation.JsonFormat;

/**
 * 实时值（realtime.yaml 的 PointValueTuple）：{@code [pointId, ts, value, quality]}。
 */
@JsonFormat(shape = JsonFormat.Shape.ARRAY)
public record PointValueResponse(String pointId, long ts, Double value, int quality) {
}
