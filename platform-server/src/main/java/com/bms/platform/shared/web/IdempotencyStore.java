package com.bms.platform.shared.web;

import java.time.Duration;
import java.util.Optional;

/**
 * 幂等键存储（api-design.md 1.1：创建类接口支持 {@code Idempotency-Key}）。
 *
 * <p>一期先用进程内实现 {@link InMemoryIdempotencyStore}；多实例部署前必须替换为 Redis 实现，
 * 否则同一请求打到不同实例时无法去重。
 */
public interface IdempotencyStore {

    /** 已成功完成的响应；不存在或仍在处理中时返回空。 */
    Optional<StoredResponse> completed(String key);

    /**
     * 占位开始处理。
     *
     * @return true 表示当前请求获得处理权；false 表示同一 key 正在处理中
     */
    boolean tryStart(String key, Duration ttl);

    /** 保存成功响应，供后续重复请求重放。 */
    void complete(String key, StoredResponse response, Duration ttl);

    /** 释放占位（失败时允许调用方用同一 key 重试）。 */
    void release(String key);
}
