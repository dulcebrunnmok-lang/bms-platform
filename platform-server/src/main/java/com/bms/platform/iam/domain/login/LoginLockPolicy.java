package com.bms.platform.iam.domain.login;

import java.time.Duration;
import java.time.Instant;

/**
 * 登录锁定策略（api-design.md 第 2 节）：连续失败 5 次锁定 15 分钟。
 *
 * <p>纯领域规则：只做状态推演，不访问数据库、不读配置。
 */
public final class LoginLockPolicy {

    /**
     * 登录失败状态。
     *
     * @param failedCount 连续失败次数
     * @param lockedUntil 锁定截止时间；未锁定为 null
     */
    public record State(int failedCount, Instant lockedUntil) {

        /** 初始状态。 */
        public static final State CLEAN = new State(0, null);

        /** 在给定时刻是否仍处于锁定中。 */
        public boolean lockedAt(Instant now) {
            return lockedUntil != null && lockedUntil.isAfter(now);
        }
    }

    private LoginLockPolicy() {
    }

    /**
     * 锁定已过期时清零，避免解锁后的第一次失败立即再次锁定。
     */
    public static State effectiveAt(State state, Instant now) {
        if (state.lockedUntil() != null && !state.lockedUntil().isAfter(now)) {
            return State.CLEAN;
        }
        return state;
    }

    /**
     * 记录一次失败；达到阈值时进入锁定。
     *
     * @param previous     当前状态（应先经过 {@link #effectiveAt}）
     * @param now          失败时刻
     * @param maxFailures  允许的连续失败次数
     * @param lockDuration 锁定时长
     */
    public static State onFailure(State previous, Instant now, int maxFailures, Duration lockDuration) {
        int failures = previous.failedCount() + 1;
        if (maxFailures > 0 && failures >= maxFailures) {
            return new State(failures, now.plus(lockDuration));
        }
        return new State(failures, null);
    }

    /** 登录成功后清零。 */
    public static State onSuccess() {
        return State.CLEAN;
    }
}
