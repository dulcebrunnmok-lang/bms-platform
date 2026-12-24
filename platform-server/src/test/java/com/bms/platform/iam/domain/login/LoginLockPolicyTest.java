package com.bms.platform.iam.domain.login;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * 登录锁定策略（api-design.md 第 2 节：连续失败 5 次锁定 15 分钟）。
 */
class LoginLockPolicyTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    private static final int MAX_FAILURES = 5;

    private static final Duration LOCK_DURATION = Duration.ofMinutes(15);

    @Test
    void onFailure_whenFailuresBelowThreshold_shouldNotLock() {
        LoginLockPolicy.State state = LoginLockPolicy.State.CLEAN;
        for (int i = 0; i < MAX_FAILURES - 1; i++) {
            state = LoginLockPolicy.onFailure(state, NOW, MAX_FAILURES, LOCK_DURATION);
        }

        assertThat(state.failedCount()).isEqualTo(4);
        assertThat(state.lockedAt(NOW)).isFalse();
    }

    @Test
    void onFailure_whenReachThreshold_shouldLockForConfiguredDuration() {
        LoginLockPolicy.State state = new LoginLockPolicy.State(4, null);

        LoginLockPolicy.State locked = LoginLockPolicy.onFailure(state, NOW, MAX_FAILURES, LOCK_DURATION);

        assertThat(locked.lockedAt(NOW)).isTrue();
        assertThat(locked.lockedUntil()).isEqualTo(NOW.plus(LOCK_DURATION));
    }

    @Test
    void effectiveAt_whenLockExpired_shouldResetCounter() {
        LoginLockPolicy.State expired = new LoginLockPolicy.State(5, NOW.minusSeconds(1));

        LoginLockPolicy.State effective = LoginLockPolicy.effectiveAt(expired, NOW);

        assertThat(effective).isEqualTo(LoginLockPolicy.State.CLEAN);
    }

    @Test
    void onFailure_afterLockExpired_shouldNotImmediatelyRelock() {
        LoginLockPolicy.State expired = new LoginLockPolicy.State(5, NOW.minusSeconds(1));
        LoginLockPolicy.State effective = LoginLockPolicy.effectiveAt(expired, NOW);

        LoginLockPolicy.State next = LoginLockPolicy.onFailure(effective, NOW, MAX_FAILURES, LOCK_DURATION);

        assertThat(next.lockedAt(NOW)).isFalse();
        assertThat(next.failedCount()).isEqualTo(1);
    }
}
