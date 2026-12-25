package com.bms.platform.energy.app;

import java.time.Duration;

/**
 * 计算任务的分布式锁（energy-calculation.md 第 10 节）：多实例部署时同一时段只计算一次。
 */
public interface CalculationLock {

    /**
     * 尝试加锁。
     *
     * @param key 锁键（含项目、时段等维度）
     * @param ttl 锁的兜底过期时间
     * @return 持有者标识（释放锁时回传）；未取到锁时返回 {@code null}
     */
    String tryLock(String key, Duration ttl);

    /** 释放锁；只有仍持有同一 token 时才删除，避免误删其它实例的锁。 */
    void unlock(String key, String token);
}
