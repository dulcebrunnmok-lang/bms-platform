package com.bms.platform.report.app;

import com.bms.platform.asset.api.ProjectLookup;
import com.bms.platform.report.infra.entity.ReportTemplateEntity;
import com.bms.platform.shared.tenant.TenantContext;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Component;

/**
 * 报表定时生成（M11）：每分钟检查一次启用模板，命中的模板生成上一个完整周期。
 * 同一模板同一周期由 {@link ReportService#generateScheduled} 去重。
 */
@Component
public class ReportScheduler {

    private static final Logger log = LoggerFactory.getLogger(ReportScheduler.class);

    private final ReportService reportService;

    private final ProjectLookup projectLookup;

    private final boolean enabled;

    public ReportScheduler(ReportService reportService, ProjectLookup projectLookup,
            @Value("${bms.report.scheduler-enabled:true}") boolean enabled) {
        this.reportService = reportService;
        this.projectLookup = projectLookup;
        this.enabled = enabled;
    }

    @Scheduled(cron = "0 * * * * *")
    public void tick() {
        if (!enabled) {
            return;
        }
        for (ReportTemplateEntity template : reportService.enabledTemplates()) {
            try {
                ZoneId zone = projectLookup.timezone(template.projectId);
                ZonedDateTime now = ZonedDateTime.now(zone);
                ZonedDateTime minuteStart = now.withSecond(0).withNano(0);
                ZonedDateTime next = CronExpression.parse(template.cronExpr)
                        .next(minuteStart.minusMinutes(1));
                if (next == null || !next.equals(minuteStart)) {
                    continue;
                }
                ReportKind kind = ReportKind.parse(template.kind);
                LocalDate today = now.toLocalDate();
                ReportKind.Period period = kind.previousPeriod(today);
                try (TenantContext.Scope ignored = TenantContext.useProject(template.projectId)) {
                    reportService.generateScheduled(template, period.from(), period.to());
                }
            } catch (RuntimeException ex) {
                log.error("定时报表生成失败 templateId={}", template.id, ex);
            }
        }
    }
}
