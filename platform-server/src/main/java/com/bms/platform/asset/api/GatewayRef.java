package com.bms.platform.asset.api;

/**
 * 项目网关的基础信息（M07 用于网关离线告警与父子抑制）。
 */
public record GatewayRef(long id, long projectId, String code, String name, boolean enabled) {
}
