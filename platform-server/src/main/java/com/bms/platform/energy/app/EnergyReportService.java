package com.bms.platform.energy.app;

import com.bms.platform.asset.api.ProjectLookup;
import com.bms.platform.energy.api.EnergyReportApi;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import org.springframework.stereotype.Service;

/** {@link EnergyReportApi} 实现：复用能耗查询的 PROJECT 维度汇总，确保报表与查询一致。 */
@Service
public class EnergyReportService implements EnergyReportApi {

    private final EnergyQueryService queryService;

    private final ProjectLookup projectLookup;

    public EnergyReportService(EnergyQueryService queryService, ProjectLookup projectLookup) {
        this.queryService = queryService;
        this.projectLookup = projectLookup;
    }

    @Override
    public List<EnergyUsageRow> usage(long projectId, String energyType, String granularity,
            LocalDate from, LocalDate to) {
        ZoneId zone = projectLookup.timezone(projectId);
        var command = new EnergyQueryCommand("PROJECT", List.of(), energyType, granularity,
                from.atStartOfDay(zone).toOffsetDateTime(),
                to.plusDays(1).atStartOfDay(zone).toOffsetDateTime().minusNanos(1), "NONE");
        return queryService.query(projectId, command).items().stream()
                .map(item -> new EnergyUsageRow(item.statTime(), item.usage(), item.carbonKg(),
                        item.quality() == null ? null : item.quality().name()))
                .toList();
    }

    @Override
    public List<HourlyUsageRow> hourly(long projectId, String energyType, OffsetDateTime from,
            OffsetDateTime to) {
        var command = new EnergyQueryCommand("PROJECT", List.of(), energyType, "HOUR", from, to, "NONE");
        return queryService.query(projectId, command).items().stream()
                .map(item -> new HourlyUsageRow(item.statTime(), item.usage()))
                .toList();
    }
}
