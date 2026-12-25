package com.bms.platform.report.app;

import com.bms.platform.alarm.api.AlarmStatisticsApi;
import com.bms.platform.asset.api.PointLookup;
import com.bms.platform.asset.api.PointRef;
import com.bms.platform.asset.api.ProjectLookup;
import com.bms.platform.energy.api.EnergyReportApi;
import com.bms.platform.timeseries.api.DigitalBucket;
import com.bms.platform.timeseries.api.PointValueType;
import com.bms.platform.timeseries.api.Resolution;
import com.bms.platform.timeseries.api.TimeSeriesRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * 报表内容生成（M11）：能耗复用 M08 汇总服务；告警读取 M07 统计；运行时长按运行状态点位的
 * 小时开关量近似累计。
 */
@Service
public class ReportContentGenerator {

    private static final List<String> DEFAULT_RUN_SEMANTIC_KEYS = List.of("supply-air-run-sensor",
            "run-status", "run-status-sensor");

    private final EnergyReportApi energyReportApi;

    private final AlarmStatisticsApi alarmStatisticsApi;

    private final PointLookup pointLookup;

    private final TimeSeriesRepository timeSeriesRepository;

    private final ProjectLookup projectLookup;

    public ReportContentGenerator(EnergyReportApi energyReportApi,
            AlarmStatisticsApi alarmStatisticsApi, PointLookup pointLookup,
            TimeSeriesRepository timeSeriesRepository, ProjectLookup projectLookup) {
        this.energyReportApi = energyReportApi;
        this.alarmStatisticsApi = alarmStatisticsApi;
        this.pointLookup = pointLookup;
        this.timeSeriesRepository = timeSeriesRepository;
        this.projectLookup = projectLookup;
    }

    public Map<String, Object> generate(long projectId, ReportKind kind, Map<String, Object> params,
            LocalDate from, LocalDate to) {
        Map<String, Object> content = switch (kind) {
            case ENERGY_DAILY, ENERGY_MONTHLY, ENERGY_YEARLY -> energy(projectId, kind, params, from, to);
            case ALARM_STAT -> alarms(projectId, from, to);
            case RUNTIME_DURATION -> runtime(projectId, params, from, to);
        };
        content.put("kind", kind.name());
        content.put("periodStart", from.toString());
        content.put("periodEnd", to.toString());
        content.put("generatedAt", OffsetDateTime.now().toString());
        return content;
    }

    private Map<String, Object> energy(long projectId, ReportKind kind, Map<String, Object> params,
            LocalDate from, LocalDate to) {
        String energyType = text(params.get("energyType"), "ELECTRICITY");
        String unit = unitOf(energyType);
        List<EnergyReportApi.EnergyUsageRow> usage = energyReportApi.usage(projectId, energyType,
                kind.granularity(), from, to);
        ZoneId zone = projectLookup.timezone(projectId);
        List<Map<String, Object>> rows = new ArrayList<>();
        BigDecimal totalUsage = BigDecimal.ZERO;
        BigDecimal totalCarbon = BigDecimal.ZERO;
        String worst = "GOOD";
        for (EnergyReportApi.EnergyUsageRow row : usage) {
            rows.add(row(Map.of(
                    "周期", periodText(row.statTime(), kind, zone),
                    "用量", scale(row.usage()),
                    "单位", unit,
                    "碳排放(kg)", scale(row.carbonKg()),
                    "质量", row.quality() == null ? "GOOD" : row.quality())));
            totalUsage = totalUsage.add(row.usage() == null ? BigDecimal.ZERO : row.usage());
            totalCarbon = totalCarbon.add(row.carbonKg() == null ? BigDecimal.ZERO : row.carbonKg());
            worst = worse(worst, row.quality());
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("能源类型", energyType);
        summary.put("总用量", scale(totalUsage));
        summary.put("单位", unit);
        summary.put("总碳排放(kg)", scale(totalCarbon));
        summary.put("数据质量", worst);
        return content(kind.label(), List.of("周期", "用量", "单位", "碳排放(kg)", "质量"), rows, summary);
    }

    private Map<String, Object> alarms(long projectId, LocalDate from, LocalDate to) {
        ZoneId zone = projectLookup.timezone(projectId);
        AlarmStatisticsApi.AlarmStatistics statistics = alarmStatisticsApi.summarize(projectId,
                from.atStartOfDay(zone).toInstant(), to.plusDays(1).atStartOfDay(zone).toInstant());
        List<Map<String, Object>> rows = new ArrayList<>();
        statistics.byLevel().forEach((level, count) ->
                rows.add(row(Map.of("维度", "级别", "名称", "级别 " + level, "数量", count))));
        statistics.byStatus().forEach((status, count) ->
                rows.add(row(Map.of("维度", "状态", "名称", status, "数量", count))));
        for (AlarmStatisticsApi.RuleCount rule : statistics.byRule()) {
            rows.add(row(Map.of("维度", "规则", "名称", rule.ruleName(), "数量", rule.count())));
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("告警总数", statistics.total());
        summary.put("最活跃规则", statistics.byRule().isEmpty() ? "—" : statistics.byRule().get(0).ruleName());
        return content("告警统计", List.of("维度", "名称", "数量"), rows, summary);
    }

    private Map<String, Object> runtime(long projectId, Map<String, Object> params, LocalDate from,
            LocalDate to) {
        List<String> keys = stringList(params.get("semanticKeys"));
        if (keys.isEmpty()) {
            keys = DEFAULT_RUN_SEMANTIC_KEYS;
        }
        List<PointRef> points = pointLookup.findBySemanticKeys(projectId, keys);
        ZoneId zone = projectLookup.timezone(projectId);
        long fromMillis = from.atStartOfDay(zone).toInstant().toEpochMilli();
        long toMillis = to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli();
        long totalMillis = Math.max(1L, toMillis - fromMillis);
        Resolution resolution = Resolution.forRange(java.time.Duration.ofMillis(totalMillis));
        double windowHours = resolution.window() == null ? 1.0D
                : resolution.window().toMinutes() / 60.0D;
        BigDecimal totalHours = BigDecimal.valueOf(totalMillis / 3_600_000.0D)
                .setScale(1, RoundingMode.HALF_UP);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (PointRef point : points) {
            if (!PointValueType.DIGITAL.name().equals(point.valueType())) {
                continue;
            }
            List<DigitalBucket> buckets = timeSeriesRepository.queryDigital(point.id(), resolution,
                    fromMillis, toMillis);
            long onBuckets = buckets.stream().filter(bucket -> bucket.last() == 1).count();
            BigDecimal onHours = BigDecimal.valueOf(onBuckets * windowHours)
                    .setScale(1, RoundingMode.HALF_UP);
            BigDecimal ratio = totalHours.signum() == 0 ? BigDecimal.ZERO
                    : onHours.multiply(BigDecimal.valueOf(100)).divide(totalHours, 2, RoundingMode.HALF_UP);
            rows.add(row(Map.of(
                    "点位 ID", point.id(),
                    "运行小时", onHours.setScale(1, RoundingMode.HALF_UP),
                    "运行占比(%)", ratio)));
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("统计小时", totalHours.setScale(1, RoundingMode.HALF_UP));
        summary.put("运行状态点数", rows.size());
        return content("运行时长统计", List.of("点位 ID", "运行小时", "运行占比(%)"), rows, summary);
    }

    private static Map<String, Object> content(String title, List<String> columns,
            List<Map<String, Object>> rows, Map<String, Object> summary) {
        Map<String, Object> content = new LinkedHashMap<>();
        content.put("title", title);
        content.put("columns", columns);
        content.put("rows", rows);
        content.put("summary", summary);
        return content;
    }

    private static Map<String, Object> row(Map<String, Object> row) {
        return new LinkedHashMap<>(row);
    }

    private static String periodText(OffsetDateTime statTime, ReportKind kind, ZoneId zone) {
        LocalDate date = statTime.atZoneSameInstant(zone).toLocalDate();
        return switch (kind) {
            case ENERGY_MONTHLY -> YearMonth.from(date).toString();
            case ENERGY_YEARLY -> Integer.toString(date.getYear());
            default -> date.toString();
        };
    }

    private static BigDecimal scale(BigDecimal value) {
        return (value == null ? BigDecimal.ZERO : value).setScale(2, RoundingMode.HALF_UP);
    }

    private static String worse(String current, String candidate) {
        if (candidate == null) {
            return current;
        }
        List<String> order = List.of("GOOD", "ESTIMATED", "INCOMPLETE");
        return order.indexOf(candidate) > order.indexOf(current) ? candidate : current;
    }

    private static String unitOf(String energyType) {
        return switch (energyType) {
            case "WATER", "GAS" -> "m3";
            case "STEAM" -> "t";
            default -> "kWh";
        };
    }

    private static String text(Object value, String fallback) {
        return value == null || value.toString().isBlank() ? fallback
                : value.toString().trim().toUpperCase(Locale.ROOT);
    }

    private static List<String> stringList(Object value) {
        if (!(value instanceof List<?> list)) {
            return List.of();
        }
        return list.stream().filter(item -> item != null && !item.toString().isBlank())
                .map(item -> item.toString().trim()).toList();
    }
}
