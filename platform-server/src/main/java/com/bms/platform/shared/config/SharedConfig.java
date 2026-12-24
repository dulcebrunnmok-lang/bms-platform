package com.bms.platform.shared.config;

import com.bms.platform.shared.web.IdempotencyStore;
import com.bms.platform.shared.web.InMemoryIdempotencyStore;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 公共基础组件的装配。
 *
 * <p>一期先用进程内幂等存储；多实例部署前替换为 Redis 实现（见 {@link IdempotencyStore}）。
 */
@Configuration(proxyBeanMethods = false)
public class SharedConfig {

    @Bean
    public IdempotencyStore idempotencyStore() {
        return new InMemoryIdempotencyStore();
    }
}
