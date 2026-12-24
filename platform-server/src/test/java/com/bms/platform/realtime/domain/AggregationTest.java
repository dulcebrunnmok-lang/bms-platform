package com.bms.platform.realtime.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bms.platform.timeseries.api.AccumBucket;
import com.bms.platform.timeseries.api.AnalogBucket;
import com.bms.platform.timeseries.api.Resolution;
import org.junit.jupiter.api.Test;

/**
 * 聚合方式与接口字面量（api-design.md 3.1）。
 */
class AggregationTest {

    private static final AnalogBucket ANALOG = new AnalogBucket(1000L, 23.5D, 20.0D, 26.0D, 21.0D, 25.0D, 12L);

    private static final AccumBucket ACCUM = new AccumBucket(1000L, 100.0D, 108.0D, 100.0D, 108.0D, 6L);

    @Test
    void parse_shouldDefaultToAvgAndIgnoreCase() {
        assertThat(Aggregation.parse(null)).isEqualTo(Aggregation.AVG);
        assertThat(Aggregation.parse(" ")).isEqualTo(Aggregation.AVG);
        assertThat(Aggregation.parse("max")).isEqualTo(Aggregation.MAX);
    }

    @Test
    void parse_shouldRejectUnknownValue() {
        assertThatThrownBy(() -> Aggregation.parse("MEDIAN")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void ofAnalog_shouldUseRequestedColumn() {
        assertThat(Aggregation.AVG.of(ANALOG)).isEqualTo(23.5D);
        assertThat(Aggregation.MIN.of(ANALOG)).isEqualTo(20.0D);
        assertThat(Aggregation.MAX.of(ANALOG)).isEqualTo(26.0D);
        assertThat(Aggregation.FIRST.of(ANALOG)).isEqualTo(21.0D);
        assertThat(Aggregation.LAST.of(ANALOG)).isEqualTo(25.0D);
    }

    @Test
    void ofAccum_shouldFallBackToLastWhenAvgIsNotStored() {
        assertThat(Aggregation.AVG.of(ACCUM)).isEqualTo(108.0D);
        assertThat(Aggregation.FIRST.of(ACCUM)).isEqualTo(100.0D);
        assertThat(Aggregation.MIN.of(ACCUM)).isEqualTo(100.0D);
    }

    @Test
    void resolutionCodes_shouldRoundTripContractLiterals() {
        assertThat(ResolutionCodes.code(Resolution.MINUTE_15)).isEqualTo("15m");
        assertThat(ResolutionCodes.parse("15m")).isEqualTo(Resolution.MINUTE_15);
        assertThat(ResolutionCodes.parse("AUTO")).isNull();
        assertThat(ResolutionCodes.parse(null)).isNull();
        assertThatThrownBy(() -> ResolutionCodes.parse("5m")).isInstanceOf(IllegalArgumentException.class);
    }
}
