package com.bms.platform.control.app;

import com.bms.platform.control.domain.RateLimits;

/**
 * 指令限频（control-safety.md 第 4 节第 9 步）：同一点位写入间隔、每用户每分钟、每项目每秒。
 *
 * <p>{@link #peek} 只判断不计数（预校验使用）；{@link #acquire} 判断并计数（正式下发使用）。
 * Redis 不可用时实现方抛出 {@code CTL-012}，控制功能整体停用。
 */
public interface CommandRateLimiter {

    RateLimitDecision peek(long projectId, long userId, long pointId, int minIntervalS, RateLimits limits);

    RateLimitDecision acquire(long projectId, long userId, long pointId, int minIntervalS, RateLimits limits);
}
