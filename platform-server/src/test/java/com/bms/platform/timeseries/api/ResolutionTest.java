package com.bms.platform.timeseries.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;

/**
 * 自动精度选择必须与 domain-model.md 10.5 的表格逐行一致。
 */
class ResolutionTest {

    @Test
    void forRange_whenWithin6Hours_shouldUseRaw() {
        assertThat(Resolution.forRange(Duration.ofHours(6))).isEqualTo(Resolution.RAW);
        assertThat(Resolution.forRange(Duration.ofMinutes(30))).isEqualTo(Resolution.RAW);
    }

    @Test
    void forRange_whenWithin3Days_shouldUseMinute1() {
        assertThat(Resolution.forRange(Duration.ofHours(6).plusSeconds(1))).isEqualTo(Resolution.MINUTE_1);
        assertThat(Resolution.forRange(Duration.ofDays(3))).isEqualTo(Resolution.MINUTE_1);
    }

    @Test
    void forRange_whenWithin31Days_shouldUseMinute15() {
        assertThat(Resolution.forRange(Duration.ofDays(3).plusMinutes(1))).isEqualTo(Resolution.MINUTE_15);
        assertThat(Resolution.forRange(Duration.ofDays(31))).isEqualTo(Resolution.MINUTE_15);
    }

    @Test
    void forRange_whenWithin365Days_shouldUseHour1() {
        assertThat(Resolution.forRange(Duration.ofDays(31).plusHours(1))).isEqualTo(Resolution.HOUR_1);
        assertThat(Resolution.forRange(Duration.ofDays(365))).isEqualTo(Resolution.HOUR_1);
    }

    @Test
    void forRange_whenLongerThanOneYear_shouldUseDay1() {
        assertThat(Resolution.forRange(Duration.ofDays(366))).isEqualTo(Resolution.DAY_1);
    }

    @Test
    void resolve_whenRangeNegative_shouldTreatAsZero() {
        TimeSeriesRepository repository = new StubRepository();

        assertThat(repository.resolve(2_000L, 1_000L)).isEqualTo(Resolution.RAW);
    }

    /** 仅用于验证默认方法的桩实现。 */
    private static final class StubRepository implements TimeSeriesRepository {

        @Override
        public void write(java.util.List<PointSample> samples) {
            throw new UnsupportedOperationException();
        }

        @Override
        public java.util.List<TsValue> queryRaw(long pointId, PointValueType type, long fromMillis,
                long toMillis) {
            throw new UnsupportedOperationException();
        }

        @Override
        public java.util.List<AnalogBucket> queryAnalog(long pointId, Resolution resolution, long fromMillis,
                long toMillis) {
            throw new UnsupportedOperationException();
        }

        @Override
        public java.util.List<DigitalBucket> queryDigital(long pointId, Resolution resolution, long fromMillis,
                long toMillis) {
            throw new UnsupportedOperationException();
        }

        @Override
        public java.util.List<AccumBucket> queryAccum(long pointId, Resolution resolution, long fromMillis,
                long toMillis) {
            throw new UnsupportedOperationException();
        }

        @Override
        public java.util.Optional<TsValue> latest(long pointId, PointValueType type) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void writeAnalogDaily(long projectId, long pointId, java.util.List<AnalogBucket> dailyBuckets) {
            throw new UnsupportedOperationException();
        }
    }
}
