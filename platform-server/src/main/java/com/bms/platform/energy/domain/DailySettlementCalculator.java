package com.bms.platform.energy.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 日结算（energy-calculation.md 第 7 节）。
 *
 * <p>“日”按项目时区划分，日用量 = 该日各小时用量之和；质量等级按缺失 → 人工 → 估算 → 完整的顺序判定。
 */
public final class DailySettlementCalculator {

    private DailySettlementCalculator() {
    }

    /** 项目时区下某一天的起止时刻（左闭右开）。 */
    public record DayBounds(Instant start, Instant end) {
    }

    /** “日”按项目时区划分（修订 A2）：Asia/Shanghai 的 2025-01-01 是 UTC 前一天 16:00 到当天 16:00。 */
    public static DayBounds dayBounds(LocalDate date, ZoneId zone) {
        return new DayBounds(date.atStartOfDay(zone).toInstant(),
                date.plusDays(1).atStartOfDay(zone).toInstant());
    }

    public static DailySettlement settle(long meterId, LocalDate date, ZoneId zone, List<HourlyUsage> hours,
            Double startReading, Double endReading, List<Long> ratioVersionIds, List<Long> replacementIds,
            List<UsageFiller.FillWindow> windows, List<DataAnomaly> anomalies) {
        double usage = 0;
        int validHours = 0;
        boolean estimated = false;
        boolean manual = false;
        for (HourlyUsage hour : hours) {
            if (hour.missing()) {
                continue;
            }
            usage += hour.usage();
            validHours++;
            estimated |= hour.quality() == EnergyQuality.ESTIMATED;
            manual |= hour.quality() == EnergyQuality.MANUAL;
        }
        int expected = hours.isEmpty() ? 24 : hours.size();
        EnergyQuality quality = EnergyQuality.COMPLETE;
        if (validHours < expected) {
            quality = EnergyQuality.INCOMPLETE;
        } else if (manual) {
            quality = EnergyQuality.MANUAL;
        } else if (estimated) {
            quality = EnergyQuality.ESTIMATED;
        }
        BigDecimal validRatio = BigDecimal.valueOf(validHours)
                .divide(BigDecimal.valueOf(expected), 4, RoundingMode.HALF_UP);

        Map<String, Object> trace = new LinkedHashMap<>();
        trace.put("startReading", startReading);
        trace.put("endReading", endReading);
        trace.put("ratioVersionIds", ratioVersionIds.stream().map(String::valueOf).toList());
        trace.put("replacementIds", replacementIds.stream().map(String::valueOf).toList());
        trace.put("estimatedHours", estimatedWindows(windows, zone));
        trace.put("anomalies", anomalyViews(anomalies, zone));
        return new DailySettlement(meterId, date, usage, quality, validRatio, trace);
    }

    private static List<Map<String, Object>> estimatedWindows(List<UsageFiller.FillWindow> windows, ZoneId zone) {
        List<Map<String, Object>> views = new ArrayList<>();
        if (windows == null) {
            return views;
        }
        for (UsageFiller.FillWindow window : windows) {
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("from", format(window.fromHourMillis(), zone));
            view.put("to", format(window.toHourMillis(), zone));
            view.put("method", window.method());
            views.add(view);
        }
        return views;
    }

    private static List<Map<String, Object>> anomalyViews(List<DataAnomaly> anomalies, ZoneId zone) {
        List<Map<String, Object>> views = new ArrayList<>();
        if (anomalies == null) {
            return views;
        }
        for (DataAnomaly anomaly : anomalies) {
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("kind", anomaly.kind());
            view.put("hour", format(anomaly.hourStartMillis(), zone));
            view.put("detail", anomaly.detail());
            views.add(view);
        }
        return views;
    }

    private static String format(long millis, ZoneId zone) {
        return Instant.ofEpochMilli(millis).atZone(zone).toOffsetDateTime().toString();
    }
}
