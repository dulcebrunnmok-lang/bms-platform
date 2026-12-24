package com.bms.gateway.driver;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 驱动注册表：平台核心只依赖 {@link DriverFactory}，新增协议只需注册工厂。
 */
public class DriverRegistry {

    private final Map<String, DriverFactory> factories = new HashMap<>();

    public DriverRegistry(List<DriverFactory> factories) {
        factories.forEach(factory -> this.factories.put(factory.protocol(), factory));
    }

    public Optional<DriverFactory> factory(String protocol) {
        return Optional.ofNullable(factories.get(protocol));
    }

    public boolean supports(String protocol) {
        return factories.containsKey(protocol);
    }
}
