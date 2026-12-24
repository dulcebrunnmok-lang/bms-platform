package com.bms.platform.alarm.app;

import java.util.Optional;

/**
 * 网关在线状态读取（Redis {@code rt:gw:{gatewayId}}，由 M04 写入）。
 */
public interface GatewayStatusSource {

    /** 在线为 true；没有状态记录时返回空（避免新装项目误报离线）。 */
    Optional<Boolean> online(long gatewayId);
}
