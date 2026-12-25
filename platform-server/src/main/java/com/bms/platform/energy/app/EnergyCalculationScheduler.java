package com.bms.platform.energy.app;

import com.bms.platform.asset.api.ProjectLookup;
import com.bms.platform.energy.infra.EnergyCalculationProperties;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 能耗计算调度（energy-calculation.md 第 10 节）。
 *
 * <ul>
 *   <li>每小时第 10 分钟：计算上一小时，给延迟数据留出时间；</li>
 *   <li>项目时区每天 01:30：结算前一天并写入 {@code energy_settlement_daily}；</li>
 *   <li>每 5 分钟：消费重算队列。</li>
 * </ul>
 *
 * <p>所有任务都先取分布式锁，保证多实例部署时同一时段只计算一次。
 */
@Component
@ConditionalOnProperty(prefix = "bms.energy.calculation", name = "scheduler-enabled",
        havingValue = "true", matchIfMissing = true)
public class EnergyCalculationScheduler {

    private static final Logger LOG = LoggerFactory.getLogger(EnergyCalculationScheduler.class);

    private final ProjectLookup projectLookup;

    private final EnergyCalculationService calculationService;

    private final EnergyRecomputeService recomputeService;

    private final CalculationLock lock;

    private final EnergyCalculationProperties properties;

    public EnergyCalculationScheduler(ProjectLookup projectLookup, EnergyCalculationService calculationService,
            EnergyRecomputeService recomputeService, CalculationLock lock,
            EnergyCalculationProperties properties) {
        this.projectLookup = projectLookup;
        this.calculationService = calculationService;
        this.recomputeService = recomputeService;
        this.lock = lock;
        this.properties = properties;
    }

    /** 每小时第 10 分钟：计算上一小时。 */
    @Scheduled(cron = "0 10 * * * *")
    public void hourlyCalculation() {
        for (Long projectId : projectLookup.activeProjectIds()) {
            ZoneId zone = projectLookup.timezone(projectId);
            Instant hourStart = ZonedDateTime.now(zone).minusHours(1).truncatedTo(ChronoUnit.HOURS).toInstant();
            String key = "hourly:" + projectId + ":" + hourStart.toEpochMilli();
            runWithLock(key, () -> calculationService.calculateHour(projectId, hourStart));
        }
    }

    /** 项目时区每天 01:30：结算前一天。 */
    @Scheduled(cron = "0 0/10 * * * *")
    public void dailySettlement() {
        for (Long projectId : projectLookup.activeProjectIds()) {
            ZoneId zone = projectLookup.timezone(projectId);
            ZonedDateTime now = ZonedDateTime.now(zone);
            if (now.getHour() != 1 || now.getMinute() < 30 || now.getMinute() >= 40) {
                continue;
            }
            LocalDate date = now.toLocalDate().minusDays(1);
            runWithLock("daily:" + projectId + ":" + date,
                    () -> calculationService.settleDay(projectId, date));
        }
    }

    /** 每 5 分钟：处理重算队列。 */
    @Scheduled(cron = "0 0/5 * * * *")
    public void recompute() {
        runWithLock("recompute", recomputeService::processBatch);
    }

    private void runWithLock(String key, Runnable action) {
        String token = lock.tryLock(key, properties.getLockTtl());
        if (token == null) {
            return;
        }
        try {
            action.run();
        } catch (RuntimeException ex) {
            LOG.warn("能耗计算任务失败 key={}", key, ex);
        } finally {
            lock.unlock(key, token);
        }
    }
}
