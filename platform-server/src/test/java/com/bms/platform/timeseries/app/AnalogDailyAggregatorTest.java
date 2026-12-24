package com.bms.platform.timeseries.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.bms.platform.timeseries.api.AnalogBucket;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class AnalogDailyAggregatorTest {

    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");

    private final AnalogDailyAggregator aggregator = new AnalogDailyAggregator();

    @Test
    void aggregate_whenHoursSpanTwoDays_shouldProduceOneBucketPerDay() {
        long day1Start = millisOf(2025, 1, 1, 0);
        long day2Start = millisOf(2025, 1, 2, 0);
        List<AnalogBucket> hourly = new ArrayList<>();
        for (int hour = 0; hour < 24; hour++) {
            hourly.add(new AnalogBucket(day1Start + hour * 3_600_000L, 10.0, 5.0, 20.0, 11.0, 12.0, 60));
        }
        hourly.add(new AnalogBucket(day2Start, 30.0, 28.0, 32.0, 29.0, 31.0, 60));

        List<AnalogBucket> daily = aggregator.aggregate(hourly, SHANGHAI);

        assertThat(daily).hasSize(2);
        assertThat(daily.get(0).tsMillis()).isEqualTo(day1Start);
        assertThat(daily.get(0).count()).isEqualTo(24 * 60L);
        assertThat(daily.get(0).avg()).isEqualTo(10.0);
        assertThat(daily.get(0).min()).isEqualTo(5.0);
        assertThat(daily.get(0).max()).isEqualTo(20.0);
        assertThat(daily.get(0).first()).isEqualTo(11.0);
        assertThat(daily.get(0).last()).isEqualTo(12.0);
        assertThat(daily.get(1).tsMillis()).isEqualTo(day2Start);
    }

    @Test
    void aggregate_shouldWeightAverageByValidPointCount() {
        long dayStart = millisOf(2025, 3, 1, 0);
        List<AnalogBucket> hourly = List.of(
                new AnalogBucket(dayStart, 10.0, 10.0, 10.0, 10.0, 10.0, 60),
                new AnalogBucket(dayStart + 3_600_000L, 20.0, 20.0, 20.0, 20.0, 20.0, 20));

        List<AnalogBucket> daily = aggregator.aggregate(hourly, SHANGHAI);

        // (10*60 + 20*20) / 80 = 12.5
        assertThat(daily).hasSize(1);
        assertThat(daily.get(0).avg()).isEqualTo(12.5);
        assertThat(daily.get(0).count()).isEqualTo(80);
    }

    @Test
    void aggregate_whenInputUnordered_shouldStillTakeChronologicalFirstAndLast() {
        long dayStart = millisOf(2025, 5, 1, 0);
        List<AnalogBucket> hourly = List.of(
                new AnalogBucket(dayStart + 3_600_000L, 1.0, 1.0, 1.0, 2.0, 3.0, 60),
                new AnalogBucket(dayStart, 1.0, 1.0, 1.0, 9.0, 8.0, 60));

        List<AnalogBucket> daily = aggregator.aggregate(hourly, SHANGHAI);

        assertThat(daily.get(0).first()).isEqualTo(9.0);
        assertThat(daily.get(0).last()).isEqualTo(3.0);
    }

    @Test
    void aggregate_whenDayHasNoValidPoints_shouldSkipThatDay() {
        long dayStart = millisOf(2025, 7, 1, 0);
        List<AnalogBucket> hourly = List.of(
                new AnalogBucket(dayStart, 0.0, 0.0, 0.0, 0.0, 0.0, 0));

        assertThat(aggregator.aggregate(hourly, SHANGHAI)).isEmpty();
    }

    @Test
    void aggregate_whenInputEmpty_shouldReturnEmptyList() {
        assertThat(aggregator.aggregate(List.of(), SHANGHAI)).isEmpty();
    }

    private static long millisOf(int year, int month, int day, int hour) {
        return LocalDateTime.of(year, month, day, hour, 0).atZone(SHANGHAI).toInstant().toEpochMilli();
    }
}
