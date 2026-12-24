package com.bms.platform.realtime.app.ws;

import com.fasterxml.jackson.annotation.JsonFormat;

/**
 * 推送的单个实时值（api-design.md 5.2：{@code [pointId, ts, value, quality]}）。
 */
@JsonFormat(shape = JsonFormat.Shape.ARRAY)
public record RtItem(String pointId, long ts, Double value, int quality) {
}
