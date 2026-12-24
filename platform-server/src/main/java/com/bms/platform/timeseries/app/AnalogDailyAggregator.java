package com.bms.platform.timeseries.app;

import com.bms.platform.timeseries.api.AnalogBucket;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 模拟量日聚合（domain-model.md 10.3 修订 A2）：基于 {@code st_analog_1h} 按项目时区的自然日计算
 * {@code st_analog_1d}，不使用 TDengine 流计算（流窗口按 UTC 对齐）。
 *
 * <p>日聚合的 avg 按有效点数加权，min/max 取极值，first/last 取当日最早/最晚小时桶的值。
 * 当天没有任何有效点时跳过该天。
 */
public class AnalogDailyAggregator {

    /**
     * @param hourly 小时聚合结果（顺序不限）
     * @param zone   项目时区（显式传入，禁止使用服务器默认时区）
     */
    public List<AnalogBucket> aggregate(List<AnalogBucket> hourly, ZoneId zone) {
        if (hourly.isEmpty()) {
            return List.of();
        }
        List<AnalogBucket> sorted = new ArrayList<>(hourly);
        sorted.sort(Comparator.comparingLong(AnalogBucket::tsMillis));

        Map<LocalDate, List<AnalogBucket>> byDay = new LinkedHashMap<>();
        for (AnalogBucket bucket : sorted) {
            LocalDate day = Instant.ofEpochMilli(bucket.tsMillis()).atZone(zone).toLocalDate();
            byDay.computeIfAbsent(day, key -> new ArrayList<>()).add(bucket);
        }

        List<AnalogBucket> daily = new ArrayList<>(byDay.size());
        byDay.forEach((day, buckets) -> {
            long count = buckets.stream().mapToLong(AnalogBucket::count).sum();
            if (count == 0) {
                return;
            }
            double weightedSum = buckets.stream().mapToDouble(b -> b.avg() * b.count()).sum();
            double min = buckets.stream().mapToDouble(AnalogBucket::min).min().orElseThrow();
            double max = buckets.stream().mapToDouble(AnalogBucket::max).max().orElseThrow();
            long dayStartMillis = day.atStartOfDay(zone).toInstant().toEpochMilli();
            daily.add(new AnalogBucket(dayStartMillis, weightedSum / count, min, max,
                    buckets.get(0).first(), buckets.get(buckets.size() - 1).last(), count));
        });
        return daily;
    }
}
