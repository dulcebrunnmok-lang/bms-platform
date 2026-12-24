package com.bms.platform.shared.config;

import com.bms.platform.shared.id.SnowflakeIdGenerator;
import com.bms.platform.shared.json.JsonSchemaValidator;
import com.bms.platform.shared.web.IdempotencyStore;
import com.bms.platform.shared.web.InMemoryIdempotencyStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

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

    /** 全局雪花 ID（审计日志等不经过 MyBatis-Plus 自动填充的写入使用）。 */
    @Bean
    public SnowflakeIdGenerator snowflakeIdGenerator(
            @Value("${bms.id.worker-id:0}") long workerId,
            @Value("${bms.id.datacenter-id:0}") long datacenterId) {
        return new SnowflakeIdGenerator(workerId, datacenterId);
    }

    /**
     * JSONB 字段的 Schema 校验器：Schema 来自 contracts/schemas（构建时复制到 classpath:schemas/）。
     */
    @Bean
    public JsonSchemaValidator jsonSchemaValidator() {
        return new JsonSchemaValidator(JsonSchemaValidator.classpath("schemas"));
    }

    /**
     * 异步任务线程池（api-design.md 第 4 节）：导出、报表等任务并发度低、单任务耗时长，
     * 因此使用小核心池 + 有界队列，避免把 Web 线程拖垮。
     */
    @Bean(name = "asyncTaskExecutor")
    public ThreadPoolTaskExecutor asyncTaskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(200);
        executor.setThreadNamePrefix("async-task-");
        return executor;
    }
}
