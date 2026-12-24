package com.bms.gateway.driver.bacnet;

import com.bms.gateway.driver.DriverFactory;
import com.bms.gateway.driver.DriverPlugin;

/** BACnet/IP 驱动工厂。 */
public final class BacnetDriverFactory implements DriverFactory {

    @Override
    public String protocol() {
        return "BACNET_IP";
    }

    @Override
    public DriverPlugin create() {
        return new BacnetDriver();
    }
}
