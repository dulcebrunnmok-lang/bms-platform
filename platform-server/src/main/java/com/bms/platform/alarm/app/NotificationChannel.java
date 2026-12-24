package com.bms.platform.alarm.app;

/**
 * 通知渠道适配器（api-design.md M07）：站内、短信、企业微信、钉钉。
 *
 * <p>新增渠道只需实现本接口并注册为 Spring Bean，通知策略即可按 {@link #kind()} 引用。
 */
public interface NotificationChannel {

    /** 渠道类型：IN_APP / SMS / WECOM / DINGTALK。 */
    String kind();

    void send(NotificationMessage message);
}
