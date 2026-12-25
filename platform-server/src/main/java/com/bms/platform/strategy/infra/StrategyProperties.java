package com.bms.platform.strategy.infra;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 策略联动配置（bms.strategy.*）。
 */
@ConfigurationProperties(prefix = "bms.strategy")
public class StrategyProperties {

    /** 是否启用分钟级日程调度（单测可关闭后直接调用 runAt）。 */
    private boolean schedulerEnabled = true;

    /** 场景动作默认间隔（秒），契约默认 2 秒。 */
    private int defaultIntervalS = 2;

    /** 单个动作间隔上限（秒），避免误配置导致长时间占用线程。 */
    private int maxIntervalS = 60;

    /** 调度锁的兜底过期时间。 */
    private Duration lockTtl = Duration.ofMinutes(2);

    public boolean isSchedulerEnabled() {
        return schedulerEnabled;
    }

    public void setSchedulerEnabled(boolean schedulerEnabled) {
        this.schedulerEnabled = schedulerEnabled;
    }

    public int getDefaultIntervalS() {
        return defaultIntervalS;
    }

    public void setDefaultIntervalS(int defaultIntervalS) {
        this.defaultIntervalS = defaultIntervalS;
    }

    public int getMaxIntervalS() {
        return maxIntervalS;
    }

    public void setMaxIntervalS(int maxIntervalS) {
        this.maxIntervalS = maxIntervalS;
    }

    public Duration getLockTtl() {
        return lockTtl;
    }

    public void setLockTtl(Duration lockTtl) {
        this.lockTtl = lockTtl;
    }
}
