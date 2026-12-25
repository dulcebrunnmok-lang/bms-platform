package com.bms.platform.strategy.app;

import com.bms.platform.asset.api.ProjectLookup;
import com.bms.platform.iam.api.AuditTrail;
import com.bms.platform.iam.api.ProjectMemberLookup;
import com.bms.platform.shared.tenant.TenantContext;
import com.bms.platform.strategy.domain.ScheduleCalculator;
import com.bms.platform.strategy.domain.SchedulePlan;
import com.bms.platform.strategy.infra.StrategyProperties;
import com.bms.platform.strategy.infra.entity.ScheduleEntity;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 日程调度（M09）：每分钟扫描所有运行项目的启用日程，命中当前分钟的时段即执行。
 *
 * <p>同一 (日程, 分钟) 通过 Redis 锁保证多实例只执行一次；创建人失去项目权限时自动停用并记录。
 */
@Component
public class StrategyScheduler {

    private static final Logger log = LoggerFactory.getLogger(StrategyScheduler.class);

    private final ProjectLookup projectLookup;

    private final ProjectMemberLookup projectMemberLookup;

    private final ScheduleService scheduleService;

    private final StrategyExecutionService executionService;

    private final StrategyLock strategyLock;

    private final StrategyProperties properties;

    private final AuditTrail auditTrail;

    public StrategyScheduler(ProjectLookup projectLookup, ProjectMemberLookup projectMemberLookup,
            ScheduleService scheduleService, StrategyExecutionService executionService,
            StrategyLock strategyLock, StrategyProperties properties, AuditTrail auditTrail) {
        this.projectLookup = projectLookup;
        this.projectMemberLookup = projectMemberLookup;
        this.scheduleService = scheduleService;
        this.executionService = executionService;
        this.strategyLock = strategyLock;
        this.properties = properties;
        this.auditTrail = auditTrail;
    }

    @Scheduled(cron = "0 * * * * *")
    public void tick() {
        if (!properties.isSchedulerEnabled()) {
            return;
        }
        runAt(Instant.now());
    }

    /** 可注入时间点的调度入口（单测直接调用）。 */
    public void runAt(Instant now) {
        Instant minute = now.truncatedTo(ChronoUnit.MINUTES);
        for (long projectId : projectLookup.activeProjectIds()) {
            // 定时线程没有 HTTP 项目上下文，必须逐项目切换后才能查询日程表
            try (TenantContext.Scope ignored = TenantContext.useProject(projectId)) {
                ZoneId zone = projectLookup.timezone(projectId);
                ZonedDateTime local = now.atZone(zone);
                LocalDate date = local.toLocalDate();
                List<ScheduleEntity> schedules = scheduleService.enabledSchedules(projectId);
                for (ScheduleEntity schedule : schedules) {
                    SchedulePlan plan = scheduleService.plan(schedule);
                    Set<LocalDate> holidays = scheduleService.holidays(projectId, plan);
                    for (SchedulePlan.Occurrence occurrence : ScheduleCalculator.occurrencesForDate(plan,
                            date, zone, holidays)) {
                        if (occurrence.skipped()
                                || !occurrence.at().truncatedTo(ChronoUnit.MINUTES).equals(minute)) {
                            continue;
                        }
                        runOccurrence(projectId, schedule, occurrence, minute);
                    }
                }
            } catch (RuntimeException ex) {
                log.error("场景调度执行失败 projectId={}", projectId, ex);
            }
        }
    }

    private void runOccurrence(long projectId, ScheduleEntity schedule,
            SchedulePlan.Occurrence occurrence, Instant minute) {
        if (!projectMemberLookup.userIds(projectId).contains(schedule.createdBy)) {
            scheduleService.disable(schedule, schedule.createdBy, "创建人已不在项目内");
            executionService.recordDisabled(projectId, null, schedule.id,
                    "创建人已不在项目内，日程已自动停用");
            return;
        }
        String key = "schedule:" + schedule.id + ":" + minute.toEpochMilli();
        String token = strategyLock.tryLock(key, properties.getLockTtl());
        if (token == null) {
            return;
        }
        // 锁不主动释放：TTL 内同一分钟重复 tick 不会重复下发（取消/失败也由 TTL 兜底）。
        var record = executionService.runSchedule(projectId, schedule.createdBy, schedule.id,
                schedule.name, occurrence.actions(), 0);
        auditTrail.record("strategy:schedule:execute", "schedule/" + schedule.id,
                Map.of("executionId", record.id));
    }
}
