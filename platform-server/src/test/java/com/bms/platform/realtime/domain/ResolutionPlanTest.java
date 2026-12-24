package com.bms.platform.realtime.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.bms.platform.timeseries.api.Resolution;
import java.time.Duration;
import org.junit.jupiter.api.Test;

/**
 * domain-model.md 10.5 的精度选择表与 api-design.md 3.1 的 maxPoints 规则。
 */
class ResolutionPlanTest {

    private static final long ONE_HOUR = Duration.ofHours(1).toMillis();

    private static final long TWO_DAYS = Duration.ofDays(2).toMillis();

    private static final long THIRTY_DAYS = Duration.ofDays(30).toMillis();

    private static final long HALF_YEAR = Duration.ofDays(200).toMillis();

    private static final long TWO_YEARS = Duration.ofDays(730).toMillis();

    @Test
    void auto_shouldFollowRangeTableForAnalog() {
        // maxPoints 取上限 5000，避免 AUTO 选出的精度再被点数限制升粗
        assertThat(ResolutionPlan.choose(null, true, ONE_HOUR, 5000)).isEqualTo(Resolution.RAW);
        assertThat(ResolutionPlan.choose(null, true, TWO_DAYS, 5000)).isEqualTo(Resolution.MINUTE_1);
        assertThat(ResolutionPlan.choose(null, true, THIRTY_DAYS, 5000)).isEqualTo(Resolution.MINUTE_15);
        assertThat(ResolutionPlan.choose(null, true, HALF_YEAR, 5000)).isEqualTo(Resolution.HOUR_1);
        assertThat(ResolutionPlan.choose(null, true, TWO_YEARS, 5000)).isEqualTo(Resolution.DAY_1);
    }

    @Test
    void auto_shouldSkipMinuteAndDayForDigitalOrAccum() {
        assertThat(ResolutionPlan.choose(null, false, TWO_DAYS, 2000)).isEqualTo(Resolution.MINUTE_15);
        assertThat(ResolutionPlan.choose(null, false, TWO_YEARS, 2000)).isEqualTo(Resolution.HOUR_1);
        assertThat(ResolutionPlan.choose(null, false, ONE_HOUR, 2000)).isEqualTo(Resolution.RAW);
    }

    @Test
    void choose_shouldEscalateUntilEstimatedPointsWithinMaxPoints() {
        // 30 天 15 分钟是 2881 点，超过 2000，自动升到 1 小时（721 点）
        assertThat(ResolutionPlan.choose(Resolution.MINUTE_15, true, THIRTY_DAYS, 2000))
                .isEqualTo(Resolution.HOUR_1);
        // 一年 1 小时是 8761 点，超过 2000，自动升到 1 天（366 点）
        assertThat(ResolutionPlan.choose(Resolution.HOUR_1, true, Duration.ofDays(365).toMillis(), 2000))
                .isEqualTo(Resolution.DAY_1);
    }

    @Test
    void choose_shouldNormalizeSpecifiedMinuteForDigital() {
        assertThat(ResolutionPlan.choose(Resolution.MINUTE_1, false, ONE_HOUR, 2000))
                .isEqualTo(Resolution.MINUTE_15);
        assertThat(ResolutionPlan.choose(Resolution.DAY_1, false, TWO_YEARS, 2000))
                .isEqualTo(Resolution.HOUR_1);
    }

    @Test
    void estimatedPoints_shouldBeZeroForRawBecauseSamplingRateIsUnknown() {
        assertThat(ResolutionPlan.estimatedPoints(Resolution.RAW, ONE_HOUR)).isZero();
        assertThat(ResolutionPlan.estimatedPoints(Resolution.HOUR_1, ONE_HOUR)).isEqualTo(2);
    }

    @Test
    void coarser_shouldStopAtCoarsestResolution() {
        assertThat(ResolutionPlan.coarser(Resolution.DAY_1, true)).isEqualTo(Resolution.DAY_1);
        assertThat(ResolutionPlan.coarser(Resolution.HOUR_1, false)).isEqualTo(Resolution.HOUR_1);
        assertThat(ResolutionPlan.coarser(Resolution.RAW, true)).isEqualTo(Resolution.MINUTE_1);
        assertThat(ResolutionPlan.coarser(Resolution.RAW, false)).isEqualTo(Resolution.MINUTE_15);
    }
}
