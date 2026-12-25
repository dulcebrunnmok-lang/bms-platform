package com.bms.platform.strategy.infra;

import com.bms.platform.strategy.app.StrategyLock;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * 策略联动基础设施：执行锁、异步执行线程池。
 */
@Configuration
@EnableConfigurationProperties(StrategyProperties.class)
public class StrategyConfiguration {

    @Bean
    StrategyLock strategyLock(StringRedisTemplate redis) {
        return new RedisStrategyLock(redis);
    }

    /** 场景异步执行使用虚拟线程，避免占用调度线程。 */
    @Bean(destroyMethod = "close")
    ExecutorService strategyExecutor() {
        return Executors.newVirtualThreadPerTaskExecutor();
    }
}
