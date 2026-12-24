package com.bms.gateway.driver.modbus;

import com.bms.gateway.driver.DriverFactory;
import com.bms.gateway.driver.DriverPlugin;

/** Modbus TCP 驱动工厂。 */
public final class ModbusTcpDriverFactory implements DriverFactory {

    @Override
    public String protocol() {
        return "MODBUS_TCP";
    }

    @Override
    public DriverPlugin create() {
        return new ModbusTcpDriver();
    }
}
