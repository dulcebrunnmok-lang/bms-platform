package com.bms.platform.control.app;

/**
 * 网关运行时状态（来自 M04 写入 Redis 的 {@code rt:gw:{gatewayId}}）。
 */
public interface GatewayStatusLookup {

    /** 网关是否在线（status = ONLINE）。Redis 不可用时抛出 {@code CTL-012}。 */
    boolean isOnline(long gatewayId);
}
