package com.bms.platform.realtime.app.view;

/**
 * 实时值（realtime.yaml 的 PointValueTuple）。
 *
 * @param pointId  点位 ID
 * @param tsMillis 设备侧采样时间（Unix 毫秒）
 * @param value    值；通讯失败时为空
 * @param quality  质量码位掩码
 */
public record RealtimeValueView(long pointId, long tsMillis, Double value, int quality) {
}
