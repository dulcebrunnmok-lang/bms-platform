package com.bms.platform.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bms.platform.ai.api.AiPermissionCodes;
import com.bms.platform.ai.app.AiAnomalyService;
import com.bms.platform.ai.app.AnalyticsClient;
import com.bms.platform.ai.web.AiAnomalyController;
import com.bms.platform.asset.api.PointLookup;
import com.bms.platform.asset.api.PointRef;
import com.bms.platform.asset.api.ProjectLookup;
import com.bms.platform.energy.api.EnergyReportApi;
import com.bms.platform.iam.api.AuditTrail;
import com.bms.platform.iam.api.DataScopeService;
import com.bms.platform.iam.web.IamSecurityExceptionHandler;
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
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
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

/** T63 验收：检测结果写入、列表过滤、用户反馈、去重与权限；AI 服务停止不影响平台。 */
@SpringBootTest(classes = AiAnomalyIntegrationTest.TestApplication.class, properties = {
        "spring.datasource.url=jdbc:h2:mem:bms_ai;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.sql.init.mode=never",
        "spring.flyway.enabled=false"
})
@AutoConfigureMockMvc(addFilters = false)
@Sql(scripts = "/ai-test-schema.sql")
class AiAnomalyIntegrationTest {

    private static final long PROJECT_ID = 1L;

    private static final long USER_ID = 4001L;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private AiAnomalyService anomalyService;

    @BeforeEach
    void setUp() {
        TenantContext.set(PROJECT_ID, USER_ID);
        signIn(USER_ID, AiPermissionCodes.ANOMALY_READ, AiPermissionCodes.ANOMALY_FEEDBACK,
                AiPermissionCodes.ANOMALY_WRITE);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
    }

    /** 验收：检测结果可查询、按反馈过滤，并支持确认异常与标记误报。 */
    @Test
    void anomaliesShouldBeListedAndFeedbackRecorded() throws Exception {
        mockMvc.perform(post("/api/v1/internal/ai/anomalies")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[{\"meterId\":\"M-1\",\"at\":\"2026-03-01T01:00:00Z\","
                                + "\"expectedUsage\":2.0,\"actualUsage\":9.0,\"score\":8.5,"
                                + "\"reason\":\"NIGHT_NOT_OFF\"}]"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.written").value(1));

        String list = mockMvc.perform(get("/api/v1/ai/anomalies"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].meterId").value("M-1"))
                .andExpect(jsonPath("$.items[0].feedback").value("NONE"))
                .andReturn().getResponse().getContentAsString();
        long anomalyId = Long.parseLong(com.jayway.jsonpath.JsonPath.read(list, "$.items[0].id").toString());

        mockMvc.perform(post("/api/v1/ai/anomalies/" + anomalyId + ":feedback")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"feedback\":\"CONFIRMED\",\"note\":\"夜间未关机\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.feedback").value("CONFIRMED"))
                .andExpect(jsonPath("$.feedbackBy").value(USER_ID));

        mockMvc.perform(get("/api/v1/ai/anomalies").param("feedback", "CONFIRMED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1));
        mockMvc.perform(get("/api/v1/ai/anomalies").param("feedback", "FALSE_POSITIVE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));

        mockMvc.perform(post("/api/v1/ai/anomalies/" + anomalyId + ":feedback")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"feedback\":\"NONE\"}"))
                .andExpect(status().isUnprocessableEntity());
    }

    /** 验收：同一表同一时刻去重，重复检测不会产生重复异常。 */
    @Test
    void writingSameAnomalyTwiceShouldKeepSingleRow() throws Exception {
        String body = "[{\"meterId\":\"M-1\",\"at\":\"2026-03-01T01:00:00Z\","
                + "\"expectedUsage\":2.0,\"actualUsage\":9.0,\"score\":8.5}]";
        mockMvc.perform(post("/api/v1/internal/ai/anomalies")
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated());
        mockMvc.perform(post("/api/v1/internal/ai/anomalies")
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated());

        Integer rows = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM ai_anomaly", Integer.class);
        assertThat(rows).isEqualTo(1);
    }

    /** 验收：AI 服务不可用时检测降级为 0，不抛错、不阻塞平台。 */
    @Test
    void detectShouldDegradeWhenAnalyticsUnavailable() {
        FakeAnalytics.failure = true;
        int written = anomalyService.detect(PROJECT_ID);
        assertThat(written).isZero();
    }

    /** 验收：分析服务可用时检测结果回写。 */
    @Test
    void detectShouldPersistAnomalies() {
        FakeAnalytics.failure = false;
        int written = anomalyService.detect(PROJECT_ID);
        assertThat(written).isEqualTo(1);
        Integer rows = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM ai_anomaly", Integer.class);
        assertThat(rows).isEqualTo(1);
    }

    /** 权限：缺少 AI 权限时 403。 */
    @Test
    void aiShouldBeForbiddenWithoutPermission() throws Exception {
        signIn(USER_ID);
        mockMvc.perform(get("/api/v1/ai/anomalies")).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/internal/ai/anomalies")
                        .contentType(MediaType.APPLICATION_JSON).content("[]"))
                .andExpect(status().isForbidden());
    }

    private void signIn(long userId, String... permissions) {
        Instant now = Instant.now();
        Jwt jwt = Jwt.withTokenValue("test-token").header("alg", "HS256")
                .subject(Long.toString(userId)).issuedAt(now).expiresAt(now.plusSeconds(600)).build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt,
                java.util.Arrays.stream(permissions).map(SimpleGrantedAuthority::new).toList(), "test"));
    }

    static class FakeAnalytics implements AnalyticsClient {

        static boolean failure;

        @Override
        public List<Detected> detect(long projectId, List<EnergyReportApi.HourlyUsageRow> usage,
                List<WeatherSample> weather) {
            if (failure) {
                throw new IllegalStateException("connection refused");
            }
            return List.of(new Detected("PROJECT",
                    Instant.parse("2026-03-01T01:00:00Z"), new BigDecimal("2.0"),
                    new BigDecimal("9.0"), new BigDecimal("8.5"), "NIGHT_NOT_OFF"));
        }
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @MapperScan("com.bms.platform.ai.infra.mapper")
    @EnableMethodSecurity
    @Import({SharedConfig.class, MybatisPlusConfig.class, GlobalExceptionHandler.class,
            IamSecurityExceptionHandler.class, TraceIdFilter.class, TenantContextFilter.class,
            AiAnomalyController.class, AiAnomalyService.class})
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
        AnalyticsClient analyticsClient() {
            return new FakeAnalytics();
        }

        @Bean
        EnergyReportApi energyReportApi() {
            return new EnergyReportApi() {

                @Override
                public List<EnergyUsageRow> usage(long projectId, String energyType, String granularity,
                        LocalDate from, LocalDate to) {
                    return List.of();
                }

                @Override
                public List<HourlyUsageRow> hourly(long projectId, String energyType,
                        OffsetDateTime from, OffsetDateTime to) {
                    List<HourlyUsageRow> rows = new ArrayList<>();
                    for (int hour = 0; hour < 100; hour += 1) {
                        rows.add(new HourlyUsageRow(from.plusHours(hour), BigDecimal.TEN));
                    }
                    return rows;
                }
            };
        }

        @Bean
        PointLookup pointLookup() {
            return new PointLookup() {

                @Override
                public List<PointRef> findByIds(long projectId, Collection<Long> pointIds) {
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
                public List<AnalogBucket> queryAnalog(long pointId, Resolution resolution,
                        long fromMillis, long toMillis) {
                    return List.of();
                }

                @Override
                public List<DigitalBucket> queryDigital(long pointId, Resolution resolution,
                        long fromMillis, long toMillis) {
                    return List.of();
                }

                @Override
                public List<AccumBucket> queryAccum(long pointId, Resolution resolution,
                        long fromMillis, long toMillis) {
                    return List.of();
                }

                @Override
                public Optional<TsValue> latest(long pointId, PointValueType type) {
                    return Optional.empty();
                }

                @Override
                public void writeAnalogDaily(long projectId, long pointId,
                        List<AnalogBucket> dailyBuckets) {
                }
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
    }
}
