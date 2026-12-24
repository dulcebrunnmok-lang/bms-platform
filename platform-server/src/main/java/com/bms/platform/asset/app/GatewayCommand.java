package com.bms.platform.asset.app;

/**
 * 网关创建/修改命令（contracts/openapi/assets.yaml 的 GatewayUpsert）。
 */
public record GatewayCommand(
        String code,
        String name,
        Long spaceId,
        String certFingerprint,
        Boolean enabled,
        Integer version) {
}
