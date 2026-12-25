package com.bms.platform.energy.infra;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 能耗计算参数（energy-calculation.md 第 5、10 节）。
 */
@ConfigurationProperties("bms.energy.calculation")
public class EnergyCalculationProperties {

    /** 缺失超过该小时数不自动补齐（默认 7 天）。 */
    private int maxGapHours = 168;

    /** 历史曲线取最近几周同一星期几、同一小时的均值。 */
    private int profileWeeks = 4;

    /** 历史曲线至少需要的有效周数，不足时平均分配。 */
    private int minProfileWeeks = 2;

    /** 查询原始读数时向前后各留出的余量（小时），用于整点插值。 */
    private int readMarginHours = 2;

    /** 每轮重算最多处理的任务数。 */
    private int recomputeBatchSize = 50;

    /** 重算任务被领取后超过该时长仍未完成，重新入队。 */
    private Duration recomputeClaimTimeout = Duration.ofMinutes(10);

    /** 计算任务锁的兜底过期时间。 */
    private Duration lockTtl = Duration.ofMinutes(30);

    /** 调度开关：测试与单机手工触发时可关闭。 */
    private boolean schedulerEnabled = true;

    /** 电网区域：解析碳排放因子时匹配 {@code carbon_factor.grid_region}，为空表示不限制。 */
    private String gridRegion;

    private Timeseries timeseries = new Timeseries();

    public int getMaxGapHours() {
        return maxGapHours;
    }

    public void setMaxGapHours(int maxGapHours) {
        this.maxGapHours = maxGapHours;
    }

    public int getProfileWeeks() {
        return profileWeeks;
    }

    public void setProfileWeeks(int profileWeeks) {
        this.profileWeeks = profileWeeks;
    }

    public int getMinProfileWeeks() {
        return minProfileWeeks;
    }

    public void setMinProfileWeeks(int minProfileWeeks) {
        this.minProfileWeeks = minProfileWeeks;
    }

    public int getReadMarginHours() {
        return readMarginHours;
    }

    public void setReadMarginHours(int readMarginHours) {
        this.readMarginHours = readMarginHours;
    }

    public int getRecomputeBatchSize() {
        return recomputeBatchSize;
    }

    public void setRecomputeBatchSize(int recomputeBatchSize) {
        this.recomputeBatchSize = recomputeBatchSize;
    }

    public Duration getRecomputeClaimTimeout() {
        return recomputeClaimTimeout;
    }

    public void setRecomputeClaimTimeout(Duration recomputeClaimTimeout) {
        this.recomputeClaimTimeout = recomputeClaimTimeout;
    }

    public Duration getLockTtl() {
        return lockTtl;
    }

    public void setLockTtl(Duration lockTtl) {
        this.lockTtl = lockTtl;
    }

    public boolean isSchedulerEnabled() {
        return schedulerEnabled;
    }

    public void setSchedulerEnabled(boolean schedulerEnabled) {
        this.schedulerEnabled = schedulerEnabled;
    }

    public String getGridRegion() {
        return gridRegion;
    }

    public void setGridRegion(String gridRegion) {
        this.gridRegion = gridRegion;
    }

    public Timeseries getTimeseries() {
        return timeseries;
    }

    public void setTimeseries(Timeseries timeseries) {
        this.timeseries = timeseries;
    }

    /** 写入小时用量用的 TDengine 连接（与 M05 的只读连接分开）。 */
    public static class Timeseries {

        private String jdbcUrl = "jdbc:TAOS-RS://localhost:6041/bms_raw";

        private String username = "root";

        private String password = "taosdata";

        public String getJdbcUrl() {
            return jdbcUrl;
        }

        public void setJdbcUrl(String jdbcUrl) {
            this.jdbcUrl = jdbcUrl;
        }

        public String getUsername() {
            return username;
        }

        public void setUsername(String username) {
            this.username = username;
        }

        public String getPassword() {
            return password;
        }

        public void setPassword(String password) {
            this.password = password;
        }
    }
}
