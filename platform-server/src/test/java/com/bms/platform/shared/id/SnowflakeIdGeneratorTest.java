package com.bms.platform.shared.id;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;
import org.junit.jupiter.api.Test;

class SnowflakeIdGeneratorTest {

    @Test
    void nextId_whenGeneratingManyIds_shouldBeUniqueAndIncreasing() {
        SnowflakeIdGenerator generator = new SnowflakeIdGenerator(1, 1);
        Set<Long> ids = new HashSet<>();
        long previous = -1L;

        for (int i = 0; i < 20_000; i++) {
            long id = generator.nextId();
            assertThat(id).isGreaterThan(previous);
            previous = id;
            ids.add(id);
        }

        assertThat(ids).hasSize(20_000);
    }

    @Test
    void constructor_whenWorkerIdOutOfRange_shouldThrow() {
        assertThatThrownBy(() -> new SnowflakeIdGenerator(32, 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("workerId");
    }

    @Test
    void constructor_whenDatacenterIdNegative_shouldThrow() {
        assertThatThrownBy(() -> new SnowflakeIdGenerator(0, -1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("datacenterId");
    }

    @Test
    void nextId_whenClockMovesBackBeyondTolerance_shouldThrow() {
        AtomicLong clock = new AtomicLong(1_000_000L);
        SnowflakeIdGenerator generator = new SnowflakeIdGenerator(1, 1, 0L, clock::get);
        generator.nextId();

        clock.addAndGet(-100);

        assertThatThrownBy(generator::nextId)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("时钟回拨");
    }

    @Test
    void nextId_whenSequenceExhaustedInSameMillisecond_shouldWaitForNextMillisecond() {
        AtomicInteger calls = new AtomicInteger();
        LongSupplier clock = () -> calls.incrementAndGet() > 4_096 ? 5_001L : 5_000L;
        SnowflakeIdGenerator generator = new SnowflakeIdGenerator(1, 1, 0L, clock);

        Set<Long> ids = new HashSet<>();
        for (int i = 0; i < 4_100; i++) {
            ids.add(generator.nextId());
        }

        assertThat(ids).hasSize(4_100);
    }
}
