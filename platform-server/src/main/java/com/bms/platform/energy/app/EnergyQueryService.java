package com.bms.platform.energy.app;

import com.bms.platform.asset.api.ProjectLookup;
import com.bms.platform.energy.app.view.EnergyQueryView;
import com.bms.platform.energy.domain.DimensionSummaryCalculator;
import com.bms.platform.energy.domain.EnergyIndicators;
import com.bms.platform.energy.domain.EnergyQuality;
import com.bms.platform.energy.infra.entity.EnergySummaryEntity;
import com.bms.platform.shared.error.BizException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * 能耗查询（energy-calculation.md 8.1~8.3；api-design.md M08 的 POST /energy/query）。
 *
 * <p>DAY / MONTH / YEAR 读取维度日汇总；HOUR 直接读取 {@code st_energy_1h} 并套用同一套分摊规则。
 * 同比（YOY）对比去年同期，环比（MOM）对比上一个等长周期；任一方质量等级为
 * {@link EnergyQuality#INCOMPLETE} 时标记不完整，调用方需要提示用户。
 */
@Service
public class EnergyQueryService {

    private static final Set<String> DIMENSIONS = Set.of(DimensionSummaryCalculator.PROJECT,
            DimensionSummaryCalculator.SPACE, DimensionSummaryCalculator.CATEGORY,
            DimensionSummaryCalculator.TENANT);

    private static final Set<String> GRANULARITIES = Set.of("HOUR", "DAY", "MONTH", "YEAR");

    private static final Set<String> COMPARES = Set.of("NONE", "YOY", "MOM");

    private final EnergySummaryService summaryService;

    private final ProjectLookup projectLookup;

    public EnergyQueryService(EnergySummaryService summaryService, ProjectLookup projectLookup) {
        this.summaryService = summaryService;
        this.projectLookup = projectLookup;
    }

    public EnergyQueryView.QueryResult query(long projectId, EnergyQueryCommand command) {
        validate(command);
        ZoneId zone = projectLookup.timezone(projectId);
        Set<String> dimensionIds = new LinkedHashSet<>(
                command.dimensionIds() == null ? List.of() : command.dimensionIds());
        boolean hourly = "HOUR".equals(command.granularity());
        LocalDate fromDate = command.from().atZoneSameInstant(zone).toLocalDate();
        LocalDate toDate = command.to().atZoneSameInstant(zone).toLocalDate();

        Map<String, Bucket> current = hourly
                ? bucketizeHourly(projectId, command, dimensionIds, zone)
                : bucketize(summaryService.rows(projectId, fromDate, toDate), command, dimensionIds, zone);
        Map<String, Bucket> compare = compareBuckets(projectId, command, dimensionIds, zone,
                fromDate, toDate);

        List<EnergyQueryView.Item> items = new ArrayList<>();
        current.values().stream()
                .sorted(Comparator.comparing(Bucket::dimId).thenComparing(Bucket::statTime))
                .forEach(bucket -> {
                    Bucket previous = compare.get(compareKey(bucket, command.granularity(), command.compare()));
                    BigDecimal compareValue = previous == null ? null : previous.usage();
                    EnergyQuality compareQuality = previous == null ? null : previous.quality();
                    EnergyIndicators.Comparison comparison = EnergyIndicators.compare(bucket.usage(),
                            compareValue, bucket.quality(), compareQuality);
                    items.add(new EnergyQueryView.Item(bucket.dimId(), bucket.statTime(), bucket.usage(),
                            bucket.carbonKg(), bucket.quality(), comparison.previous(),
                            comparison.changePct(), comparison.incomplete()));
                });
        return new EnergyQueryView.QueryResult(unitOf(command.energyType()), items);
    }

    private Map<String, Bucket> bucketize(List<EnergySummaryEntity> rows, EnergyQueryCommand command,
            Set<String> dimensionIds, ZoneId zone) {
        Map<String, Bucket> buckets = new LinkedHashMap<>();
        for (EnergySummaryEntity row : rows) {
            if (!matches(row.dimKind, row.dimId, command, dimensionIds)) {
                continue;
            }
            LocalDate date = row.statDate;
            String period;
            java.time.OffsetDateTime statTime;
            switch (command.granularity()) {
                case "DAY" -> {
                    period = date.toString();
                    statTime = date.atStartOfDay(zone).toOffsetDateTime();
                }
                case "MONTH" -> {
                    YearMonth month = YearMonth.from(date);
                    period = month.toString();
                    statTime = month.atDay(1).atStartOfDay(zone).toOffsetDateTime();
                }
                default -> {
                    period = Integer.toString(date.getYear());
                    statTime = date.withDayOfYear(1).atStartOfDay(zone).toOffsetDateTime();
                }
            }
            merge(buckets, row.dimId, period, statTime, row.usage, row.carbonKg,
                    EnergyQuality.valueOf(row.quality), Boolean.TRUE.equals(row.factorStale));
        }
        return buckets;
    }

    private Map<String, Bucket> bucketizeHourly(long projectId, EnergyQueryCommand command,
            Set<String> dimensionIds, ZoneId zone) {
        return bucketizeHourly(projectId, command, dimensionIds, zone, command.from().toInstant(),
                command.to().toInstant());
    }

    /** 对比周期的汇总：同比取去年同期，环比取上一个等长周期。 */
    private Map<String, Bucket> compareBuckets(long projectId, EnergyQueryCommand command,
            Set<String> dimensionIds, ZoneId zone, LocalDate fromDate, LocalDate toDate) {
        String mode = command.compare();
        if (mode == null || "NONE".equals(mode)) {
            return Map.of();
        }
        boolean hourly = "HOUR".equals(command.granularity());
        if ("YOY".equals(mode)) {
            if (hourly) {
                return bucketizeHourly(projectId, command, dimensionIds, zone,
                        command.from().toInstant().atZone(zone).minusYears(1).toInstant(),
                        command.to().toInstant().atZone(zone).minusYears(1).toInstant());
            }
            return bucketize(summaryService.rows(projectId, fromDate.minusYears(1), toDate.minusYears(1)),
                    command, dimensionIds, zone);
        }
        // MOM：上一个等长周期。
        if (hourly) {
            long millis = ChronoUnit.MILLIS.between(command.from(), command.to());
            Instant from = command.from().toInstant().minusMillis(millis);
            return bucketizeHourly(projectId, command, dimensionIds, zone, from,
                    command.from().toInstant());
        }
        LocalDate compareFrom;
        LocalDate compareTo = fromDate.minusDays(1);
        switch (command.granularity()) {
            case "MONTH" -> {
                long months = ChronoUnit.MONTHS.between(YearMonth.from(fromDate), YearMonth.from(toDate)) + 1;
                compareFrom = fromDate.minusMonths(months);
            }
            case "YEAR" -> {
                long years = toDate.getYear() - fromDate.getYear() + 1L;
                compareFrom = fromDate.minusYears(years);
            }
            default -> compareFrom = fromDate.minusDays(ChronoUnit.DAYS.between(fromDate, toDate) + 1);
        }
        return bucketize(summaryService.rows(projectId, compareFrom, compareTo), command, dimensionIds,
                zone);
    }

    private Map<String, Bucket> bucketizeHourly(long projectId, EnergyQueryCommand command,
            Set<String> dimensionIds, ZoneId zone, Instant from, Instant to) {
        List<EnergySummaryService.HourlySummary> rows = summaryService.hourly(projectId, from, to);
        Map<String, Bucket> buckets = new LinkedHashMap<>();
        for (EnergySummaryService.HourlySummary summary : rows) {
            DimensionSummaryCalculator.SummaryRow row = summary.row();
            if (!matches(row.dimKind(), row.dimId(), command, dimensionIds)) {
                continue;
            }
            Instant hour = Instant.ofEpochMilli(summary.hourStartMillis());
            merge(buckets, row.dimId(), Long.toString(summary.hourStartMillis()),
                    hour.atZone(zone).toOffsetDateTime(), row.usage(), summary.carbonKg(), row.quality(),
                    summary.factorStale());
        }
        return buckets;
    }

    private String compareKey(Bucket bucket, String granularity, String compare) {
        if (compare == null || "NONE".equals(compare) || "YOY".equals(compare)) {
            java.time.OffsetDateTime shifted = bucket.statTime().minusYears(1);
            return bucket.dimId() + "|" + periodKey(shifted, granularity);
        }
        return bucket.dimId() + "|" + periodKey(bucket.statTime().minus(1,
                granularity.equals("HOUR") ? ChronoUnit.HOURS : ChronoUnit.DAYS), granularity);
    }

    private static String periodKey(java.time.OffsetDateTime statTime, String granularity) {
        return switch (granularity) {
            case "HOUR" -> Long.toString(statTime.toInstant().toEpochMilli());
            case "DAY" -> statTime.toLocalDate().toString();
            case "MONTH" -> YearMonth.from(statTime).toString();
            default -> Integer.toString(statTime.getYear());
        };
    }

    private static boolean matches(String dimKind, String dimId, EnergyQueryCommand command,
            Set<String> dimensionIds) {
        if (!command.dimension().equals(dimKind)) {
            return false;
        }
        return dimensionIds.isEmpty() || dimensionIds.contains(dimId);
    }

    private static void merge(Map<String, Bucket> buckets, String dimId, String period,
            java.time.OffsetDateTime statTime, BigDecimal usage, BigDecimal carbonKg,
            EnergyQuality quality, boolean stale) {
        String key = dimId + "|" + period;
        Bucket existing = buckets.get(key);
        if (existing == null) {
            buckets.put(key, new Bucket(dimId, statTime, usage, carbonKg, quality, stale));
        } else {
            buckets.put(key, new Bucket(dimId, statTime, existing.usage().add(usage),
                    existing.carbonKg().add(carbonKg), EnergyQuality.worst(existing.quality(), quality),
                    existing.stale() || stale));
        }
    }

    private static String unitOf(String energyType) {
        return switch (energyType == null ? "" : energyType) {
            case "WATER", "GAS" -> "m3";
            case "STEAM" -> "t";
            default -> "kWh";
        };
    }

    private static void validate(EnergyQueryCommand command) {
        if (command.dimension() == null || !DIMENSIONS.contains(command.dimension())) {
            throw BizException.invalidArgument("dimension 只能是 PROJECT/SPACE/CATEGORY/TENANT");
        }
        if (command.energyType() == null || command.energyType().isBlank()) {
            throw BizException.invalidArgument("energyType 不能为空");
        }
        if (command.granularity() == null || !GRANULARITIES.contains(command.granularity())) {
            throw BizException.invalidArgument("granularity 只能是 HOUR/DAY/MONTH/YEAR");
        }
        if (command.compare() != null && !COMPARES.contains(command.compare())) {
            throw BizException.invalidArgument("compare 只能是 NONE/YOY/MOM");
        }
        if (command.from() == null || command.to() == null) {
            throw BizException.invalidArgument("from 与 to 不能为空");
        }
        if (command.from().isAfter(command.to())) {
            throw BizException.invalidArgument("from 不能晚于 to");
        }
    }

    /** 聚合中的一个时间粒度取值。 */
    private record Bucket(String dimId, java.time.OffsetDateTime statTime, BigDecimal usage,
            BigDecimal carbonKg, EnergyQuality quality, boolean stale) {
    }
}
