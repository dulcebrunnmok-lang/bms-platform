package com.bms.platform.timeseries.api;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class QualityCodesTest {

    @Test
    void isBackfill_whenBitNotSet_shouldBeFalse() {
        assertThat(QualityCodes.isBackfill(QualityCodes.GOOD)).isFalse();
        assertThat(QualityCodes.isBackfill(QualityCodes.STALE)).isFalse();
    }

    @Test
    void isBackfill_whenCombinedWithOtherBits_shouldBeTrue() {
        assertThat(QualityCodes.isBackfill(QualityCodes.BACKFILL | QualityCodes.OVERRIDDEN)).isTrue();
    }

    @Test
    void isCounted_whenStatisticExcludedBitSet_shouldBeFalse() {
        int[] excluded = {QualityCodes.STALE, QualityCodes.COMM_FAIL, QualityCodes.OUT_OF_RANGE,
                QualityCodes.DEVICE_FAULT, QualityCodes.CONFIG_ERROR};
        for (int bit : excluded) {
            assertThat(QualityCodes.isCounted(bit)).as("bit 0x%04x", bit).isFalse();
        }
    }

    @Test
    void isCounted_whenOnlyStatisticIncludedBitsSet_shouldBeTrue() {
        assertThat(QualityCodes.isCounted(QualityCodes.BACKFILL | QualityCodes.ESTIMATED
                | QualityCodes.MANUAL | QualityCodes.OVERRIDDEN)).isTrue();
    }

    @Test
    void notCountedMask_shouldMatchDocumentedBits() {
        assertThat(QualityCodes.notCountedMask()).isEqualTo(0x0001 | 0x0002 | 0x0004 | 0x0040 | 0x0100);
    }
}
