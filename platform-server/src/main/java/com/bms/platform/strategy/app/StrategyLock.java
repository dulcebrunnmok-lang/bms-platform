package com.bms.platform.strategy.app;

import java.time.Duration;

/**
 * 定时执行场景/日程的分布式锁（多实例部署时同一分钟只执行一次）。
 */
public interface StrategyLock {

    String tryLock(String key, Duration ttl);

    void unlock(String key, String token);
}
