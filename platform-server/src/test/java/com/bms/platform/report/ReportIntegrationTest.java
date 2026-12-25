package com.bms.platform.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bms.platform.alarm.api.AlarmStatisticsApi;
import com.bms.platform.asset.api.PointLookup;
import com.bms.platform.asset.api.PointRef;
import com.bms.platform.asset.api.ProjectLookup;
import com.bms.platform.energy.api.EnergyReportApi;
import com.bms.platform.iam.api.DataScopeService;
import com.bms.platform.iam.api.AuditTrail;
import com.bms.platform.iam.web.IamSecurityExceptionHandler;
import com.bms.platform.report.api.ReportPermissionCodes;
import com.bms.platform.report.app.ReportAccessGuard;
import com.bms.platform.report.app.ReportContentGenerator;
import com.bms.platform.report.app.ReportExporter;
import com.bms.platform.report.app.ReportService;
import com.bms.platform.report.web.ReportController;
import com.bms.platform.shared.asynctask.AsyncTaskService;
import com.bms.platform.shared.config.SharedConfig;
import com.bms.platform.shared.error.GlobalExceptionHandler;
import com.bms.platform.shared.mybatis.MybatisPlusConfig;
import com.bms.platform.shared.tenant.TenantContext;
import com.bms.platform.shared.web.TenantContextFilter;
import com.bms.platform.shared.web.TraceIdFilter;
import com.bms.platform.timeseries.api.AccumBucket;
import com.bms.platform.timeseries.api.AnalogBucket;
import com.bms.platform.timeseries.api.DigitalBucket;
import com.bms.platform.timeseries.api.PointSample;
import com.bms.platform.timeseries.api.PointValueType;
import com.bms.platform.timeseries.api.Resolution;
import com.bms.platform.timeseries.api.TimeSeriesRepository;
import com.bms.platform.timeseries.api.TsValue;
import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;

/** T61 验收：内置模板、异步生成、内容与导出（XLSX/PDF）以及权限。 */
@SpringBootTest(classes = ReportIntegrationTest.TestApplication.class, properties = {
        "spring.datasource.url=jdbc:h2:mem:bms_report;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.sql.init.mode=never",
        "spring.flyway.enabled=false"
})
@AutoConfigureMockMvc(addFilters = false)
@Sql(scripts = "/report-test-schema.sql")
class ReportIntegrationTest {

    private static final long PROJECT_ID = 1L;

    private static final long USER_ID = 2001L;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        TenantContext.set(PROJECT_ID, USER_ID);
        signIn(USER_ID, ReportPermissionCodes.TEMPLATE_READ, ReportPermissionCodes.TEMPLATE_WRITE,
                ReportPermissionCodes.REPORT_READ, ReportPermissionCodes.REPORT_GENERATE);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
    }

    /** 验收：内置 5 个模板，初始化幂等。 */
    @Test
    void builtinTemplatesShouldBeCreatedOnce() throws Exception {
        mockMvc.perform(post("/api/v1/report-templates/builtin"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(5));
        mockMvc.perform(post("/api/v1/report-templates/builtin"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(5));
    }

    /** 验收：异步生成月报，内容与能耗报表数据接口一致（同源汇总），并可导出 Excel/PDF。 */
    @Test
    void monthlyReportShouldGenerateAndExport() throws Exception {
        mockMvc.perform(post("/api/v1/report-templates/builtin")).andExpect(status().isOk());
        String templates = mockMvc.perform(get("/api/v1/report-templates"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Map<String, Object>> list = JsonPath.read(templates, "$");
        Map<String, Object> monthly = list.stream()
                .filter(item -> "ENERGY_MONTHLY".equals(item.get("kind"))).findFirst().orElseThrow();
        String templateId = monthly.get("id").toString();

        String generated = mockMvc.perform(post("/api/v1/reports:generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"templateId\":\"" + templateId + "\","
                                + "\"periodStart\":\"2026-02-01\",\"periodEnd\":\"2026-02-28\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.taskId").exists())
                .andReturn().getResponse().getContentAsString();
        long reportId = Long.parseLong(JsonPath.read(generated, "$.reportId").toString());

        awaitReport(reportId);

        mockMvc.perform(get("/api/v1/reports/" + reportId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("ENERGY_MONTHLY"))
                .andExpect(jsonPath("$.content.rows.length()").value(2))
                .andExpect(jsonPath("$.content.summary.总用量").value(150.00));

        byte[] xlsx = mockMvc.perform(get("/api/v1/reports/" + reportId + "/export").param("format", "XLSX"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        assertThat(xlsx.length).isGreaterThan(4);
        assertThat(xlsx[0]).isEqualTo((byte) 'P');
        assertThat(xlsx[1]).isEqualTo((byte) 'K');

        byte[] pdf = mockMvc.perform(get("/api/v1/reports/" + reportId + "/export").param("format", "PDF"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        assertThat(new String(pdf, 0, 5, java.nio.charset.StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
        assertThat(pdf.length).isGreaterThan(1000);
    }

    /** 权限：缺少报表权限时 403。 */
    @Test
    void readShouldBeForbiddenWithoutPermission() throws Exception {
        signIn(USER_ID);
        mockMvc.perform(get("/api/v1/reports")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/report-templates")).andExpect(status().isForbidden());
    }

    /** 参数：非法周期返回 422。 */
    @Test
    void invalidPeriodShouldBeRejected() throws Exception {
        mockMvc.perform(post("/api/v1/report-templates/builtin")).andExpect(status().isOk());
        String templates = mockMvc.perform(get("/api/v1/report-templates")).andReturn()
                .getResponse().getContentAsString();
        String templateId = JsonPath.read(templates, "$[0].id").toString();
        mockMvc.perform(post("/api/v1/reports:generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"templateId\":\"" + templateId + "\","
                                + "\"periodStart\":\"2026-03-05\",\"periodEnd\":\"2026-03-01\"}"))
                .andExpect(status().isUnprocessableEntity());
    }

    private void awaitReport(long reportId) throws Exception {
        for (int attempt = 0; attempt < 100; attempt += 1) {
            String statusValue = jdbcTemplate.queryForObject(
                    "SELECT status FROM report_record WHERE id = ?", String.class, reportId);
            if ("SUCCEEDED".equals(statusValue)) {
                return;
            }
            if ("FAILED".equals(statusValue)) {
                throw new AssertionError("报表生成失败：" + jdbcTemplate.queryForObject(
                        "SELECT error FROM report_record WHERE id = ?", String.class, reportId));
            }
            Thread.sleep(30);
        }
        throw new AssertionError("报表未在预期时间内生成：" + reportId);
    }

    private void signIn(long userId, String... permissions) {
        Instant now = Instant.now();
        Jwt jwt = Jwt.withTokenValue("test-token").header("alg", "HS256")
                .subject(Long.toString(userId)).issuedAt(now).expiresAt(now.plusSeconds(600)).build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt,
                java.util.Arrays.stream(permissions).map(SimpleGrantedAuthority::new).toList(), "test"));
    }

    @org.springframework.boot.SpringBootConfiguration
    @EnableAutoConfiguration
    @MapperScan({"com.bms.platform.report.infra.mapper", "com.bms.platform.shared.asynctask"})
    @org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity
    @Import({SharedConfig.class, MybatisPlusConfig.class, GlobalExceptionHandler.class,
            IamSecurityExceptionHandler.class, TraceIdFilter.class, TenantContextFilter.class,
            ReportController.class, ReportService.class, ReportContentGenerator.class,
            ReportExporter.class, ReportAccessGuard.class, AsyncTaskService.class})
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

        @Bean
        AuditTrail auditTrail() {
            return (action, target, detail) -> {
            };
        }

        @Bean
        ProjectLookup projectLookup() {
            return new ProjectLookup() {

                @Override
                public ZoneId timezone(long projectId) {
                    return ZoneId.of("Asia/Shanghai");
                }

                @Override
                public List<Long> activeProjectIds() {
                    return List.of(PROJECT_ID);
                }
            };
        }

        @Bean
        EnergyReportApi energyReportApi() {
            return new EnergyReportApi() {

                @Override
                public List<EnergyUsageRow> usage(long projectId, String energyType, String granularity,
                        LocalDate from, LocalDate to) {
                    return List.of(
                            new EnergyUsageRow(from.atStartOfDay(ZoneId.of("Asia/Shanghai"))
                                    .toOffsetDateTime(), new BigDecimal("100.00"),
                                    new BigDecimal("50.00"), "GOOD"),
                            new EnergyUsageRow(from.plusDays(1).atStartOfDay(ZoneId.of("Asia/Shanghai"))
                                    .toOffsetDateTime(), new BigDecimal("50.00"),
                                    new BigDecimal("25.00"), "GOOD"));
                }

                @Override
                public List<HourlyUsageRow> hourly(long projectId, String energyType,
                        OffsetDateTime from, OffsetDateTime to) {
                    return List.of();
                }
            };
        }

        @Bean
        AlarmStatisticsApi alarmStatisticsApi() {
            return (projectId, from, to) -> new AlarmStatisticsApi.AlarmStatistics(2,
                    Map.of(2, 1, 3, 1), Map.of("ACTIVE", 1, "CLEARED", 1),
                    List.of(new AlarmStatisticsApi.RuleCount("高温告警", 2)));
        }

        @Bean
        PointLookup pointLookup() {
            return new PointLookup() {

                @Override
                public List<PointRef> findByIds(long projectId, java.util.Collection<Long> pointIds) {
                    return List.of();
                }

                @Override
                public List<PointRef> findBySemanticKeys(long projectId,
                        java.util.Collection<String> semanticKeys) {
                    return List.of();
                }
            };
        }

        @Bean
        TimeSeriesRepository timeSeriesRepository() {
            return new TimeSeriesRepository() {

                @Override
                public void write(List<PointSample> samples) {
                }

                @Override
                public List<TsValue> queryRaw(long pointId, PointValueType type, long fromMillis,
                        long toMillis) {
                    return List.of();
                }

                @Override
                public List<AnalogBucket> queryAnalog(long pointId, Resolution resolution, long fromMillis,
                        long toMillis) {
                    return List.of();
                }

                @Override
                public List<DigitalBucket> queryDigital(long pointId, Resolution resolution, long fromMillis,
                        long toMillis) {
                    return List.of();
                }

                @Override
                public List<AccumBucket> queryAccum(long pointId, Resolution resolution, long fromMillis,
                        long toMillis) {
                    return List.of();
                }

                @Override
                public Optional<TsValue> latest(long pointId, PointValueType type) {
                    return Optional.empty();
                }

                @Override
                public void writeAnalogDaily(long projectId, long pointId, List<AnalogBucket> dailyBuckets) {
                }
            };
        }

    }
}
