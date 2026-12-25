package com.bms.platform.energy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

import com.bms.platform.asset.api.ProjectLookup;
import com.bms.platform.energy.app.CarbonFactorResolver;
import com.bms.platform.energy.app.EnergyCalculationService;
import com.bms.platform.energy.app.EnergyRecomputeService;
import com.bms.platform.energy.app.EnergySettlementService;
import com.bms.platform.energy.app.EnergySummaryService;
import com.bms.platform.energy.domain.MeterCalculation;
import com.bms.platform.energy.infra.EnergyCalculationProperties;
import com.bms.platform.energy.infra.entity.EnergySettlementEntity;
import com.bms.platform.shared.config.SharedConfig;
import com.bms.platform.shared.mybatis.MybatisPlusConfig;
import com.bms.platform.shared.tenant.TenantContext;
import com.bms.platform.timeseries.api.EnergyHour;
import com.bms.platform.timeseries.api.EnergyUsageStore;
import com.bms.platform.timeseries.api.PointValueType;
import com.bms.platform.timeseries.api.TimeSeriesRepository;
import com.bms.platform.timeseries.api.TsValue;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;

/**
 * T41 验收（H2 + Mock 时序库）：energy-calculation.md 第 12 节的
 * 10（网关离线 → 补传重算）、13（人工修正后重算生成差异）、9（按历史曲线补齐）
 * 以及重算队列与幂等。
 */
@SpringBootTest(classes = EnergyCalculationIntegrationTest.TestApplication.class, properties = {
        "spring.datasource.url=jdbc:h2:mem:bms_energy;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=YEAR;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.sql.init.mode=never",
        "spring.flyway.enabled=false"
})
@Sql(scripts = "/energy-test-schema.sql")
class EnergyCalculationIntegrationTest {

    private static final long PROJECT_ID = 1L;

    private static final long USER_ID = 1001L;

    private static final long METER_ID = 301L;

    private static final long POINT_ID = 9001L;

    private static final long GAP_METER_ID = 302L;

    private static final long GAP_POINT_ID = 9002L;

    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");

    private static final LocalDate DATE = LocalDate.of(2025, 1, 1);

    private static final long HOUR = MeterCalculation.HOUR_MILLIS;

    private static final long DAY_START = DATE.atStartOfDay(SHANGHAI).toInstant().toEpochMilli();

    @Autowired
    private EnergyCalculationService calculationService;

    @Autowired
    private EnergySettlementService settlementService;

    @Autowired
    private EnergyRecomputeService recomputeService;

    @Autowired
    private InMemoryEnergyUsageStore usageStore;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockBean
    private TimeSeriesRepository timeSeriesRepository;

    @MockBean
    private ProjectLookup projectLookup;

    private final Map<Long, List<TsValue>> readingsByPoint = new HashMap<>();

    @BeforeEach
    void setUp() {
        TenantContext.set(PROJECT_ID, USER_ID);
        when(projectLookup.timezone(anyLong())).thenReturn(SHANGHAI);
        when(projectLookup.activeProjectIds()).thenReturn(List.of(PROJECT_ID));
        when(timeSeriesRepository.queryRaw(anyLong(), any(PointValueType.class), anyLong(), anyLong()))
                .thenAnswer(invocation -> readingsByPoint.getOrDefault(invocation.getArgument(0), List.of()));

        jdbcTemplate.update("INSERT INTO project (id, code, name, timezone, status) VALUES (?, ?, ?, ?, ?)",
                PROJECT_ID, "p1", "测试项目", "Asia/Shanghai", "ACTIVE");
        insertMeter(METER_ID, "M301", POINT_ID);
        insertMeter(GAP_METER_ID, "M302", GAP_POINT_ID);

        readingsByPoint.put(POINT_ID, series(0, 24, 1000));
        readingsByPoint.put(GAP_POINT_ID, series(0, 24, 5000));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        readingsByPoint.clear();
    }

    /** 用例 10：网关仍离线时结算为 INCOMPLETE，补传后重算变为 COMPLETE 且 calc_version 加 1。 */
    @Test
    void case10_offlineThenBackfillShouldRecalculate() {
        readingsByPoint.put(POINT_ID, series(0, 21, 1000));

        calculationService.settleDay(PROJECT_ID, DATE);

        EnergySettlementEntity offline = settlementService.find(PROJECT_ID, METER_ID, DATE);
        assertThat(offline.quality).isEqualTo("INCOMPLETE");
        assertThat(offline.usage).isEqualByComparingTo(new BigDecimal("210.0"));
        assertThat(offline.validRatio).isEqualByComparingTo(new BigDecimal("0.8750"));
        assertThat(offline.calcVersion).isEqualTo(1);

        readingsByPoint.put(POINT_ID, series(0, 24, 1000));
        calculationService.settleDay(PROJECT_ID, DATE);

        EnergySettlementEntity backfilled = settlementService.find(PROJECT_ID, METER_ID, DATE);
        assertThat(backfilled.quality).isEqualTo("COMPLETE");
        assertThat(backfilled.usage).isEqualByComparingTo(new BigDecimal("240.0"));
        assertThat(backfilled.calcVersion).isEqualTo(2);
    }

    /** 用例 13：已人工修正后自动重算，修正值不被覆盖，生成待审核差异记录。 */
    @Test
    void case13_adjustedSettlementShouldNotBeOverwritten() {
        calculationService.settleDay(PROJECT_ID, DATE);
        settlementService.adjust(PROJECT_ID, METER_ID, DATE, new BigDecimal("250"), "人工核对", USER_ID);

        calculationService.settleDay(PROJECT_ID, DATE);

        EnergySettlementEntity entity = settlementService.find(PROJECT_ID, METER_ID, DATE);
        assertThat(entity.usage).isEqualByComparingTo(new BigDecimal("250"));
        assertThat(entity.quality).isEqualTo("MANUAL");
        assertThat(entity.adjusted).isTrue();
        assertThat(entity.originalUsage).isEqualByComparingTo(new BigDecimal("240.0"));
        // 修正时 +1，重算不再覆盖也不再加 version
        assertThat(entity.calcVersion).isEqualTo(2);

        Map<String, Object> diff = jdbcTemplate.queryForMap(
                "SELECT settled_usage, recomputed_usage, status FROM energy_settlement_diff WHERE meter_id = ?",
                METER_ID);
        assertThat(diff.get("settled_usage").toString()).isEqualTo("250.0000");
        assertThat(diff.get("recomputed_usage").toString()).isEqualTo("240.0000");
        assertThat(diff.get("status")).isEqualTo("PENDING_REVIEW");
    }

    /** 用例 9：断线 3 小时后恢复，按最近 4 周同一小时的历史曲线补齐并标记 ESTIMATED。 */
    @Test
    void case9_gapShouldBeFilledByHistoricalProfile() {
        List<TsValue> readings = new ArrayList<>();
        readings.add(reading(0, 5000));
        readings.add(reading(1, 5010));
        readings.add(reading(4, 5100));
        for (int hour = 5; hour <= 24; hour++) {
            readings.add(reading(hour, 5100 + 10L * (hour - 4)));
        }
        readingsByPoint.put(GAP_POINT_ID, readings);
        // 最近两周同一小时的历史用量：10、20、30
        for (int week = 1; week <= 2; week++) {
            for (int hour = 1; hour <= 3; hour++) {
                usageStore.writeHourly(PROJECT_ID, GAP_METER_ID, List.of(
                        new EnergyHour(DAY_START + hour * HOUR - week * 7 * 24 * HOUR, hour * 10.0, 0)));
            }
        }

        calculationService.settleDay(PROJECT_ID, DATE);

        EnergySettlementEntity entity = settlementService.find(PROJECT_ID, GAP_METER_ID, DATE);
        assertThat(entity.quality).isEqualTo("ESTIMATED");
        assertThat(entity.usage).isEqualByComparingTo(new BigDecimal("300.0"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> estimated = (List<Map<String, Object>>) entity.trace.get("estimatedHours");
        assertThat(estimated).hasSize(1);
        assertThat(estimated.get(0).get("method")).isEqualTo("PROFILE");
    }

    /** 补传数据进入重算队列后，定时任务重算对应小时与日结算。 */
    @Test
    void recomputeQueueShouldRecalculateSettlement() {
        jdbcTemplate.update("INSERT INTO ts_recompute_task (project_id, point_id, value_type, from_ms, to_ms, "
                        + "status, attempts) VALUES (?, ?, ?, ?, ?, 'PENDING', 0)",
                PROJECT_ID, POINT_ID, "ACCUM", DAY_START + 2 * HOUR, DAY_START + 3 * HOUR);

        int processed = recomputeService.processBatch();

        assertThat(processed).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM ts_recompute_task WHERE point_id = ?", String.class, POINT_ID))
                .isEqualTo("DONE");
        EnergySettlementEntity entity = settlementService.find(PROJECT_ID, METER_ID, DATE);
        assertThat(entity.usage).isEqualByComparingTo(new BigDecimal("240.0"));
        assertThat(entity.calcVersion).isEqualTo(1);
    }

    private void insertMeter(long id, String code, long pointId) {
        jdbcTemplate.update("INSERT INTO meter (id, project_id, code, name, meter_kind, point_id, energy_type, "
                        + "unit, enabled, deleted, version) VALUES (?, ?, ?, ?, 'PHYSICAL', ?, 'ELEC', 'kWh', "
                        + "TRUE, FALSE, 0)",
                id, PROJECT_ID, code, code, pointId);
    }

    /** 从本地 0 点开始、每小时一个读数，读数 = 基数 + 10 × 小时。 */
    private static List<TsValue> series(int fromHour, int toHour, double base) {
        List<TsValue> values = new ArrayList<>();
        for (int hour = fromHour; hour <= toHour; hour++) {
            values.add(reading(hour, base + 10L * hour));
        }
        return values;
    }

    private static TsValue reading(int hour, double value) {
        long ts = DAY_START + hour * HOUR;
        return new TsValue(ts, value, 0, ts);
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @MapperScan("com.bms.platform.energy.infra.mapper")
    @EnableConfigurationProperties(EnergyCalculationProperties.class)
    @Import({SharedConfig.class, MybatisPlusConfig.class, EnergyCalculationService.class,
            EnergySettlementService.class, EnergyRecomputeService.class, EnergySummaryService.class,
            CarbonFactorResolver.class})
    static class TestApplication {

        @Bean
        InMemoryEnergyUsageStore energyUsageStore() {
            return new InMemoryEnergyUsageStore();
        }
    }

    /** 进程内的小时用量存储：同一小时重复写入覆盖。 */
    static class InMemoryEnergyUsageStore implements EnergyUsageStore {

        private final Map<Long, Map<Long, EnergyHour>> data = new ConcurrentHashMap<>();

        @Override
        public void writeHourly(long projectId, long meterId, List<EnergyHour> hours) {
            Map<Long, EnergyHour> byHour = data.computeIfAbsent(meterId, key -> new ConcurrentHashMap<>());
            hours.forEach(hour -> byHour.put(hour.hourStartMillis(), hour));
        }

        @Override
        public List<EnergyHour> queryHourly(long meterId, long fromMillis, long toMillis) {
            Map<Long, EnergyHour> byHour = data.getOrDefault(meterId, Map.of());
            return byHour.values().stream()
                    .filter(hour -> hour.hourStartMillis() >= fromMillis && hour.hourStartMillis() < toMillis)
                    .sorted(java.util.Comparator.comparingLong(EnergyHour::hourStartMillis))
                    .toList();
        }
    }
}
