package com.bms.platform.asset.domain;

/**
 * 通道协议（domain-model 6.2）。
 *
 * <p>协议决定 {@code field_device.address} 与 {@code point.address} 的必填字段，
 * 以及 JSONB Schema 是否有对应分支（contracts/schemas）。OPC UA 暂无地址 Schema。
 */
public enum ChannelProtocol {

    BACNET_IP,
    MODBUS_TCP,
    MODBUS_RTU,
    OPC_UA,
    DLT645;

    /** 通信设备地址中用于区分协议分支的必填字段；没有对应 Schema 分支时返回 null。 */
    public String deviceAddressField() {
        return switch (this) {
            case BACNET_IP -> "deviceInstance";
            case MODBUS_TCP, MODBUS_RTU -> "slaveId";
            case DLT645 -> "meterAddress";
            case OPC_UA -> null;
        };
    }

    /** 是否存在该协议的 JSONB 地址 Schema（OPC UA 暂缺，契约补齐后再启用校验）。 */
    public boolean supportsAddressSchema() {
        return this != OPC_UA;
    }

    /** 点位地址中用于区分协议分支的必填字段；没有对应 Schema 分支时返回 null。 */
    public String pointAddressField() {
        return switch (this) {
            case BACNET_IP -> "objectType";
            case MODBUS_TCP, MODBUS_RTU -> "registerAddress";
            case DLT645 -> "dataIdentifier";
            case OPC_UA -> null;
        };
    }
}
