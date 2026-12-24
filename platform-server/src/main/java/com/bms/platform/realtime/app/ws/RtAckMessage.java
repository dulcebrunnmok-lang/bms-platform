package com.bms.platform.realtime.app.ws;

import java.util.List;

/**
 * 订阅回执（api-design.md 5.2：无权访问的点位直接忽略并在回执中列出）。
 *
 * @param t        固定为 {@code rt.ack}
 * @param viewId   视图 ID
 * @param accepted 实际订阅的点位数
 * @param ignored  被忽略的点位（不存在或无权访问）
 * @param reason   订阅失败的原因；成功时为 {@code null}
 */
public record RtAckMessage(String t, String viewId, int accepted, List<String> ignored, String reason) {

    public static final String TYPE = "rt.ack";

    public static RtAckMessage accepted(String viewId, int accepted, List<String> ignored) {
        return new RtAckMessage(TYPE, viewId, accepted, ignored, null);
    }

    public static RtAckMessage rejected(String viewId, String reason) {
        return new RtAckMessage(TYPE, viewId, 0, List.of(), reason);
    }
}
