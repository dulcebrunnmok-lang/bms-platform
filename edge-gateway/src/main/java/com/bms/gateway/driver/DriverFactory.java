package com.bms.gateway.driver;

/**
 * 驱动工厂：按通道协议创建驱动实例（BACnet/Modbus 见 T22）。
 */
public interface DriverFactory {

    /** 通道协议名，与 assets.yaml 的 {@code ChannelProtocol} 一致。 */
    String protocol();

    DriverPlugin create();
}
