package com.bms.platform.realtime.app.ws;

import java.util.List;

/**
 * 实时值推送（api-design.md 5.2）：{@code {"t":"rt","viewId":"graphic-123","items":[...]}}。
 */
public record RtPushMessage(String t, String viewId, List<RtItem> items) {

    public static final String TYPE = "rt";

    public RtPushMessage(String viewId, List<RtItem> items) {
        this(TYPE, viewId, items);
    }
}
