package com.bms.gateway.model;

/**
 * 统一消息信封（mqtt-protocol 第 3 节）：新增字段不升级版本，消费方忽略未知字段。
 */
public record Envelope(int v, String mid, long ts, String type, Object body) {

    public static final int VERSION = 1;

    public static Envelope of(String mid, long ts, String type, Object body) {
        return new Envelope(VERSION, mid, ts, type, body);
    }
}
