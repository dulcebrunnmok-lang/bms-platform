package com.bms.platform.realtime.app.ws;

/**
 * 推送通道（端口）：由 STOMP 实现（{@code /user/queue/rt}），测试可替换为内存实现。
 */
public interface RealtimePushChannel {

    /** 向指定用户的 {@code /user/queue/rt} 推送。 */
    void pushToUser(long userId, Object payload);
}
