package com.bms.platform.timeseries.infra;

import static org.assertj.core.api.Assertions.assertThat;

import com.bms.platform.timeseries.api.AnalogBucket;
import com.bms.platform.timeseries.api.PointSample;
import com.bms.platform.timeseries.api.PointValueType;
import com.bms.platform.timeseries.api.QualityCodes;
import com.bms.platform.timeseries.api.RecomputeTask;
import com.bms.platform.timeseries.api.Resolution;
import com.bms.platform.timeseries.api.TsValue;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * T05 验收测试：真实 TDengine 容器（无 Docker 时自动跳过，CI 中执行）。
 *
 * <p>表结构 DDL 与 deploy/tdengine/init-tdengine.sql 保持一致（测试内联，避免依赖工作目录）。
 * 使用 taosAdapter（6041）的 REST JDBC，测试机无需安装 TDengine 客户端。
 */
@Testcontainers(disabledWithoutDocker = true)
class TdengineTimeSeriesRepositoryIT {

    private static final long PROJECT_ID = 1L;
    private static final long GATEWAY_ID = 10L;

    @Container
    private static final GenericContainer<?> TDENGINE =
            new GenericContainer<>(DockerImageName.parse("tdengine/tdengine:3.3.6.13"))
                    .withEnv("TAOS_FQDN", "tdengine")
                    .withExposedPorts(6041)
                    .withStartupTimeout(Duration.ofMinutes(5));

    private static TdengineTimeSeriesRepository repository;
    private static InMemoryRecomputeQueue recomputeQueue;

    @BeforeAll
    static void setUp() {
        DriverManagerDataSource dataSource = new DriverManagerDataSource();
        dataSource.setDriverClassName("com.taosdata.jdbc.rs.RestfulDriver");
        dataSource.setUrl("jdbc:TAOS-RS://" + TDENGINE.getHost() + ":" + TDENGINE.getMappedPort(6041)
                + "/?user=root&password=taosdata&timezone=UTC");
        dataSource.setUsername("root");
        dataSource.setPassword("taosdata");

        JdbcTemplate admin = new JdbcTemplate(dataSource);
        createSchema(admin);

        recomputeQueue = new InMemoryRecomputeQueue();
        repository = new TdengineTimeSeriesRepository(dataSource, recomputeQueue);
    }

    @Test
    void write_whenOneHundredThousandRows_shouldBeQueryableInOrder() {
        long pointId = 900_001L;
        long startMillis = 1_735_689_600_000L; // 2025-01-01T00:00:00Z，整分钟对齐
        List<PointSample> samples = new ArrayList<>(100_000);
        for (int i = 0; i < 100_000; i++) {
            long ts = startMillis + i * 1_000L;
            samples.add(new PointSample(PROJECT_ID, pointId, GATEWAY_ID, PointValueType.ANALOG,
                    ts, ts + 50L, 20.0 + i, QualityCodes.GOOD));
        }

        repository.write(samples);

        List<TsValue> rows = repository.queryRaw(pointId, PointValueType.ANALOG,
                startMillis, startMillis + 100_000_000L);
        assertThat(rows).hasSize(100_000);
        assertThat(rows.get(0).tsMillis()).isEqualTo(startMillis);
        assertThat(rows.get(0).value()).isEqualTo(20.0);
        assertThat(rows.get(99_999).tsMillis()).isEqualTo(startMillis + 99_999_000L);
        assertThat(rows.get(99_999).value()).isEqualTo(20.0 + 99_999);
    }

    @Test
    void latest_afterWrite_shouldReturnNewestRow() {
        long pointId = 900_002L;
        long ts = 1_735_689_660_000L;
        repository.write(List.of(
                new PointSample(PROJECT_ID, pointId, GATEWAY_ID, PointValueType.DIGITAL, ts, ts, 0, QualityCodes.GOOD),
                new PointSample(PROJECT_ID, pointId, GATEWAY_ID, PointValueType.DIGITAL,
                        ts + 60_000L, ts + 60_000L, 1, QualityCodes.GOOD)));

        assertThat(repository.latest(pointId, PointValueType.DIGITAL))
                .hasValueSatisfying(latest -> {
                    assertThat(latest.tsMillis()).isEqualTo(ts + 60_000L);
                    assertThat(latest.value()).isEqualTo(1.0);
                });
    }

    @Test
    void write_whenQualityHasBackfill_shouldEnqueueRecomputeTask() {
        long pointId = 900_003L;
        long from = 1_735_690_000_000L;
        repository.write(List.of(
                new PointSample(PROJECT_ID, pointId, GATEWAY_ID, PointValueType.ANALOG,
                        from, from, 1.0, QualityCodes.BACKFILL),
                new PointSample(PROJECT_ID, pointId, GATEWAY_ID, PointValueType.ANALOG,
                        from + 60_000L, from + 60_000L, 2.0, QualityCodes.BACKFILL)));

        List<RecomputeTask> tasks = recomputeQueue.poll(10);
        assertThat(tasks).hasSize(1);
        RecomputeTask task = tasks.get(0);
        assertThat(task.pointId()).isEqualTo(pointId);
        assertThat(task.fromMillis()).isEqualTo(from);
        assertThat(task.toMillis()).isEqualTo(from + 60_000L);
    }

    @Test
    void write_whenQualityIsGood_shouldNotEnqueueRecomputeTask() {
        long pointId = 900_004L;
        long ts = 1_735_691_000_000L;
        recomputeQueue.poll(Integer.MAX_VALUE);

        repository.write(List.of(
                new PointSample(PROJECT_ID, pointId, GATEWAY_ID, PointValueType.ANALOG,
                        ts, ts, 1.0, QualityCodes.GOOD)));

        assertThat(recomputeQueue.poll(10)).isEmpty();
    }

    @Test
    void writeAnalogDaily_thenQueryDayResolution_shouldReturnBucket() {
        long pointId = 900_005L;
        long dayStart = 1_735_689_600_000L;
        repository.writeAnalogDaily(PROJECT_ID, pointId, List.of(
                new AnalogBucket(dayStart, 12.5, 10.0, 15.0, 11.0, 14.0, 1440)));

        List<AnalogBucket> daily = repository.queryAnalog(pointId, Resolution.DAY_1,
                dayStart, dayStart + 86_400_000L);

        assertThat(daily).hasSize(1);
        assertThat(daily.get(0).avg()).isEqualTo(12.5);
        assertThat(daily.get(0).count()).isEqualTo(1440);
    }

    /** 与 deploy/tdengine/init-tdengine.sql 同步的最小 DDL。 */
    private static void createSchema(JdbcTemplate jdbc) {
        jdbc.execute("CREATE DATABASE IF NOT EXISTS bms_raw PRECISION 'ms' KEEP 730 DURATION 10");
        jdbc.execute("CREATE DATABASE IF NOT EXISTS bms_agg PRECISION 'ms' KEEP 365000 DURATION 10");

        jdbc.execute("CREATE STABLE IF NOT EXISTS bms_raw.st_analog (ts TIMESTAMP, val DOUBLE, q SMALLINT, "
                + "rts TIMESTAMP) TAGS (project_id BIGINT, point_id BIGINT, gateway_id BIGINT)");
        jdbc.execute("CREATE STABLE IF NOT EXISTS bms_raw.st_digital (ts TIMESTAMP, val INT, q SMALLINT, "
                + "rts TIMESTAMP) TAGS (project_id BIGINT, point_id BIGINT, gateway_id BIGINT)");
        jdbc.execute("CREATE STABLE IF NOT EXISTS bms_raw.st_accum (ts TIMESTAMP, val DOUBLE, q SMALLINT, "
                + "rts TIMESTAMP) TAGS (project_id BIGINT, point_id BIGINT, gateway_id BIGINT)");

        for (String stable : List.of("st_analog_1m", "st_analog_15m", "st_analog_1h", "st_analog_1d")) {
            jdbc.execute("CREATE STABLE IF NOT EXISTS bms_agg." + stable
                    + " (ts TIMESTAMP, avg_val DOUBLE, min_val DOUBLE, max_val DOUBLE, "
                    + "first_val DOUBLE, last_val DOUBLE, cnt BIGINT) TAGS (project_id BIGINT, point_id BIGINT)");
        }
        for (String stable : List.of("st_digital_15m", "st_digital_1h")) {
            jdbc.execute("CREATE STABLE IF NOT EXISTS bms_agg." + stable
                    + " (ts TIMESTAMP, last_val INT, changes INT) TAGS (project_id BIGINT, point_id BIGINT)");
        }
        for (String stable : List.of("st_accum_15m", "st_accum_1h")) {
            jdbc.execute("CREATE STABLE IF NOT EXISTS bms_agg." + stable
                    + " (ts TIMESTAMP, first_val DOUBLE, last_val DOUBLE, min_val DOUBLE, max_val DOUBLE, "
                    + "cnt BIGINT) TAGS (project_id BIGINT, point_id BIGINT)");
        }
    }
}
