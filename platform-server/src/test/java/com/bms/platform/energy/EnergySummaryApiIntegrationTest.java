package com.bms.platform.energy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bms.platform.asset.api.ProjectLookup;
import com.bms.platform.asset.api.SpaceAreaLookup;
import com.bms.platform.energy.api.EnergyPermissionCodes;
import com.bms.platform.energy.app.CarbonFactorResolver;
import com.bms.platform.energy.app.EnergyAccessGuard;
import com.bms.platform.energy.app.EnergyAdjustService;
import com.bms.platform.energy.app.EnergyBalanceService;
import com.bms.platform.energy.app.EnergyKpiService;
import com.bms.platform.energy.app.EnergyQueryService;
import com.bms.platform.energy.app.EnergyRecalcService;
import com.bms.platform.energy.app.EnergyRecomputeService;
import com.bms.platform.energy.app.EnergySettlementService;
import com.bms.platform.energy.app.EnergySummaryService;
import com.bms.platform.energy.infra.EnergyCalculationProperties;
import com.bms.platform.energy.web.EnergyQueryController;
import com.bms.platform.iam.api.DataScopeService;
import com.bms.platform.iam.web.IamSecurityExceptionHandler;
import com.bms.platform.shared.asynctask.AsyncTaskService;
import com.bms.platform.shared.config.SharedConfig;
import com.bms.platform.shared.error.GlobalExceptionHandler;
import com.bms.platform.shared.mybatis.MybatisPlusConfig;
import com.bms.platform.shared.tenant.TenantContext;
import com.bms.platform.shared.web.IdempotencyKeyFilter;
import com.bms.platform.shared.web.TenantContextFilter;
import com.bms.platform.shared.web.TraceIdFilter;
import com.bms.platform.timeseries.api.EnergyUsageStore;
import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;

/**
 * T42 验收（H2 + MockMvc）：分摊与维度汇总（含“未分配”）、碳排放、指标、同比环比提示、
 * 总分表平衡、单表日结算查询与人工修正。
 */
@SpringBootTest(classes = EnergySummaryApiIntegrationTest.TestApplication.class, properties = {
        "spring.datasource.url=jdbc:h2:mem:bms_energy_summary;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=YEAR;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.sql.init.mode=never",
        "spring.flyway.enabled=false"
})
@AutoConfigureMockMvc(addFilters = false)
@Sql(scripts = "/energy-summary-test-schema.sql")
class EnergySummaryApiIntegrationTest {

    private static final long PROJECT_ID = 1L;

    private static final long USER_ID = 1001L;

    private static final long METER_A = 301L;

    private static final long METER_B = 302L;

    private static final long PARENT_METER = 401L;

    private static final long CHILD_METER = 402L;

    private static final LocalDate DATE = LocalDate.of(2025, 1, 1);

    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");

    private static final String FROM = "2025-01-01T00:00:00+08:00";

    private static final String TO = "2025-01-01T23:59:59+08:00";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private EnergySummaryService summaryService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockBean
    private ProjectLookup projectLookup;

    @MockBean
    private SpaceAreaLookup spaceAreaLookup;

    @MockBean
    private EnergyUsageStore energyUsageStore;

    @MockBean
    private AsyncTaskService asyncTaskService;

    @MockBean
    private EnergyRecomputeService recomputeService;

    @BeforeEach
    void setUp() {
        TenantContext.set(PROJECT_ID, USER_ID);
        signIn(USER_ID, EnergyPermissionCodes.SUMMARY_READ, EnergyPermissionCodes.SETTLEMENT_READ,
                EnergyPermissionCodes.SETTLEMENT_ADJUST, EnergyPermissionCodes.SUMMARY_RECALC);
        when(projectLookup.timezone(anyLong())).thenReturn(SHANGHAI);
        when(projectLookup.activeProjectIds()).thenReturn(List.of(PROJECT_ID));
        when(spaceAreaLookup.totalArea(PROJECT_ID)).thenReturn(new BigDecimal("120"));
        when(energyUsageStore.queryHourly(anyLong(), anyLong(), anyLong())).thenReturn(List.of());

        jdbcTemplate.update("DELETE FROM energy_summary_daily");
        jdbcTemplate.update("DELETE FROM energy_settlement_daily");
        jdbcTemplate.update("DELETE FROM meter_allocation");
        jdbcTemplate.update("DELETE FROM carbon_factor");
        jdbcTemplate.update("DELETE FROM meter");
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
    }

    /** 验收：各维度汇总后的总和与项目总用量一致（含“未分配”）。 */
    @Test
    void dimensionTotalsShouldEqualProjectUsage() throws Exception {
        insertMeter(METER_A, "M301", null, "A", 9001L);
        insertMeter(METER_B, "M302", null, null, 9002L);
        insertSettlement(5001L, METER_A, "240.0");
        insertSettlement(5002L, METER_B, "120.0");
        insertAllocation(7001L, METER_A, "SPACE", "10", "0.6");
        insertAllocation(7002L, METER_A, "SPACE", "11", "0.4");
        summaryService.recalculate(PROJECT_ID, DATE);

        List<Map<String, Object>> project = query("PROJECT", null);
        assertThat(project).hasSize(1);
        assertThat(decimal(project.get(0).get("usage"))).isEqualByComparingTo("360");

        List<Map<String, Object>> spaces = query("SPACE", null);
        assertThat(decimal(usageOf(spaces, "10"))).isEqualByComparingTo("144");
        assertThat(decimal(usageOf(spaces, "11"))).isEqualByComparingTo("96");
        assertThat(decimal(usageOf(spaces, "UNALLOCATED"))).isEqualByComparingTo("120");
        assertThat(spaces.stream().map(item -> decimal(item.get("usage")))
                .reduce(BigDecimal.ZERO, BigDecimal::add)).isEqualByComparingTo("360");

        List<Map<String, Object>> categories = query("CATEGORY", null);
        assertThat(decimal(usageOf(categories, "A"))).isEqualByComparingTo("240");
        assertThat(decimal(usageOf(categories, "UNALLOCATED"))).isEqualByComparingTo("120");
        assertThat(categories.stream().map(item -> decimal(item.get("usage")))
                .reduce(BigDecimal.ZERO, BigDecimal::add)).isEqualByComparingTo("360");
    }

    /** 碳排放与指标：EUI = 用电量 ÷ 建筑面积，单位面积碳排放 = 碳排 ÷ 面积。 */
    @Test
    void carbonAndKpiShouldBeCalculated() throws Exception {
        insertMeter(METER_A, "M301", null, null, 9001L);
        insertSettlement(5001L, METER_A, "360.0");
        jdbcTemplate.update("INSERT INTO carbon_factor (id, project_id, energy_type, grid_region, year, factor, "
                + "unit) VALUES (8001, NULL, 'ELEC', NULL, 2025, 0.5, 'tCO2/MWh')");
        summaryService.recalculate(PROJECT_ID, DATE);

        List<Map<String, Object>> project = query("PROJECT", null);
        assertThat(decimal(project.get(0).get("carbonKg"))).isEqualByComparingTo("180");

        mockMvc.perform(get("/api/v1/energy/kpi")
                        .header("X-Project-Id", Long.toString(PROJECT_ID))
                        .param("from", DATE.toString()).param("to", DATE.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.code=='EUI')].value").value(3.0))
                .andExpect(jsonPath("$.items[?(@.code=='CARBON_INTENSITY')].value").value(1.5))
                .andExpect(jsonPath("$.items[?(@.code=='CARBON')].value").value(180.0));
    }

    /** 同比对比周期数据缺失时，结果带不完整提示。 */
    @Test
    void yearOverYearShouldFlagIncomplete() throws Exception {
        insertMeter(METER_A, "M301", null, null, 9001L);
        insertSettlement(5001L, METER_A, "360.0");
        summaryService.recalculate(PROJECT_ID, DATE);

        String body = mockMvc.perform(post("/api/v1/energy/query")
                        .header("X-Project-Id", Long.toString(PROJECT_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"dimension":"PROJECT","energyType":"ELEC","granularity":"DAY",
                                 "from":"%s","to":"%s","compare":"YOY"}
                                """.formatted(FROM, TO)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat((Boolean) JsonPath.read(body, "$.items[0].compareIncomplete")).isTrue();
    }

    /** 总分表平衡：损耗率超过阈值时标记异常。 */
    @Test
    void balanceShouldReportLossRate() throws Exception {
        insertMeter(PARENT_METER, "M401", null, null, 9101L);
        insertMeter(CHILD_METER, "M402", PARENT_METER, null, 9102L);
        insertSettlement(5101L, PARENT_METER, "300.0");
        insertSettlement(5102L, CHILD_METER, "200.0");
        summaryService.recalculate(PROJECT_ID, DATE);

        String body = mockMvc.perform(get("/api/v1/energy/balance")
                        .header("X-Project-Id", Long.toString(PROJECT_ID))
                        .param("from", DATE.toString()).param("to", DATE.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].energyType").value("ELEC"))
                .andReturn().getResponse().getContentAsString();
        assertThat(decimal(JsonPath.read(body, "$.items[0].lossRate"))).isEqualByComparingTo("33.33");
        assertThat((Boolean) JsonPath.read(body, "$.items[0].anomaly")).isTrue();
    }

    /** 人工修正：质量变为 MANUAL，并触发维度汇总重算（项目总用量随之变化）。 */
    @Test
    void adjustShouldUpdateSettlementAndSummary() throws Exception {
        insertMeter(METER_A, "M301", null, null, 9001L);
        insertMeter(METER_B, "M302", null, null, 9002L);
        insertSettlement(5001L, METER_A, "240.0");
        insertSettlement(5002L, METER_B, "120.0");
        summaryService.recalculate(PROJECT_ID, DATE);

        mockMvc.perform(post("/api/v1/energy/settlements/5001:adjust")
                        .header("X-Project-Id", Long.toString(PROJECT_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usage\":250,\"reason\":\"人工核对\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usage").value(250))
                .andExpect(jsonPath("$.quality").value("MANUAL"));

        List<Map<String, Object>> project = query("PROJECT", null);
        assertThat(decimal(project.get(0).get("usage"))).isEqualByComparingTo("370");

        mockMvc.perform(get("/api/v1/energy/settlements")
                        .header("X-Project-Id", Long.toString(PROJECT_ID))
                        .param("meterId", Long.toString(METER_A))
                        .param("quality", "MANUAL"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].adjusted").value(true));
    }

    private List<Map<String, Object>> query(String dimension, List<String> dimensionIds) throws Exception {
        String ids = dimensionIds == null || dimensionIds.isEmpty() ? ""
                : "\"dimensionIds\":[" + dimensionIds.stream().map(id -> "\"" + id + "\"")
                        .reduce((left, right) -> left + "," + right).orElse("") + "],";
        String body = mockMvc.perform(post("/api/v1/energy/query")
                        .header("X-Project-Id", Long.toString(PROJECT_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"dimension":"%s",%s"energyType":"ELEC","granularity":"DAY",
                                 "from":"%s","to":"%s","compare":"NONE"}
                                """.formatted(dimension, ids, FROM, TO)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.items");
    }

    private static Object usageOf(List<Map<String, Object>> items, String dimId) {
        return items.stream().filter(item -> dimId.equals(item.get("dimId"))).findFirst()
                .map(item -> item.get("usage"))
                .orElse(null);
    }

    private static BigDecimal decimal(Object value) {
        return value == null ? null : new BigDecimal(value.toString());
    }

    private void insertMeter(long id, String code, Long parentId, String categoryCode, long pointId) {
        jdbcTemplate.update("INSERT INTO meter (id, project_id, code, name, meter_kind, point_id, energy_type, "
                        + "unit, parent_id, category_code, loss_threshold_pct, enabled, deleted, version) "
                        + "VALUES (?, ?, ?, ?, 'PHYSICAL', ?, 'ELEC', 'kWh', ?, ?, 5, TRUE, FALSE, 0)",
                id, PROJECT_ID, code, code, pointId, parentId, categoryCode);
    }

    private void insertSettlement(long id, long meterId, String usage) {
        jdbcTemplate.update("INSERT INTO energy_settlement_daily (id, project_id, meter_id, stat_date, usage, "
                        + "quality, valid_ratio, calc_version, adjusted) VALUES (?, ?, ?, ?, ?, 'COMPLETE', 1, 1, FALSE)",
                id, PROJECT_ID, meterId, DATE, new BigDecimal(usage));
    }

    private void insertAllocation(long id, long meterId, String targetKind, String targetId,
            String coefficient) {
        jdbcTemplate.update("INSERT INTO meter_allocation (id, project_id, meter_id, target_kind, target_id, "
                        + "coefficient, effective_from) VALUES (?, ?, ?, ?, ?, ?, ?)",
                id, PROJECT_ID, meterId, targetKind, targetId, new BigDecimal(coefficient),
                OffsetDateTime.parse("2024-12-31T16:00:00Z"));
    }

    private void signIn(long userId, String... permissions) {
        Instant now = Instant.now();
        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "HS256")
                .subject(Long.toString(userId))
                .issuedAt(now)
                .expiresAt(now.plusSeconds(600))
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt,
                java.util.Arrays.stream(permissions).map(SimpleGrantedAuthority::new).toList(), "test"));
    }

    @org.springframework.boot.SpringBootConfiguration
    @EnableAutoConfiguration
    @MapperScan("com.bms.platform.energy.infra.mapper")
    @EnableConfigurationProperties(EnergyCalculationProperties.class)
    @EnableMethodSecurity
    @Import({SharedConfig.class, MybatisPlusConfig.class, GlobalExceptionHandler.class,
            IamSecurityExceptionHandler.class, IdempotencyKeyFilter.class, TraceIdFilter.class,
            TenantContextFilter.class, EnergyQueryController.class, EnergyQueryService.class,
            EnergyKpiService.class, EnergyBalanceService.class, EnergySettlementService.class,
            EnergyAdjustService.class, EnergyRecalcService.class, EnergySummaryService.class,
            CarbonFactorResolver.class, EnergyAccessGuard.class})
    static class TestApplication {

        @Bean
        DataScopeService dataScopeService() {
            return new DataScopeService() {

                @Override
                public Set<Long> accessibleProjectIds(long userId) {
                    return Set.of(PROJECT_ID);
                }

                @Override
                public boolean canAccessProject(long userId, long projectId) {
                    return projectId == PROJECT_ID;
                }

                @Override
                public boolean canAccessWholeProject(long userId, long projectId) {
                    return true;
                }

                @Override
                public Set<Long> visibleSpaceRoots(long userId, long projectId) {
                    return Set.of();
                }

                @Override
                public boolean isSpaceVisible(long userId, long projectId, long spaceId) {
                    return true;
                }
            };
        }
    }
}
