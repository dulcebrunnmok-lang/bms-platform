package com.bms.platform.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bms.platform.asset.api.SpaceVisibilityLookup;
import com.bms.platform.asset.infra.AssetPointLookup;
import com.bms.platform.iam.api.DataScopeService;
import com.bms.platform.realtime.app.RealtimeSnapshotReader;
import com.bms.platform.realtime.domain.Snapshot;
import com.bms.platform.shared.asynctask.AsyncTaskService;
import com.bms.platform.shared.config.SharedConfig;
import com.bms.platform.shared.error.GlobalExceptionHandler;
import com.bms.platform.shared.mybatis.MybatisPlusConfig;
import com.bms.platform.shared.tenant.TenantContext;
import com.bms.platform.shared.web.IdempotencyKeyFilter;
import com.bms.platform.shared.web.TenantContextFilter;
import com.bms.platform.shared.web.TraceIdFilter;
import com.bms.platform.timeseries.api.AnalogBucket;
import com.bms.platform.timeseries.api.DigitalBucket;
import com.bms.platform.timeseries.api.PointValueType;
import com.bms.platform.timeseries.api.Resolution;
import com.bms.platform.timeseries.api.TimeSeriesRepository;
import com.bms.platform.timeseries.api.TsValue;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.SpringBootApplication;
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
 * T24 验收（H2 + MockMvc + Mock 时序库/Redis）：
 * <ul>
 *   <li>/rt/values 按数据权限（项目 + 空间子树）过滤，返回 {@code [pointId, ts, value, quality]}；</li>
 *   <li>/ts/query 的 AUTO 精度选择、RAW 超 maxPoints 时自动升精度、聚合方式与开关量精度映射；</li>
 *   <li>/ts/export 返回 202 + taskId，后台任务写出 CSV 并登记在 async_task。</li>
 * </ul>
 */
@SpringBootTest(classes = RealtimeQueryIntegrationTest.TestApplication.class, properties = {
        "spring.datasource.url=jdbc:h2:mem:bms_realtime;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.sql.init.mode=never",
        "spring.flyway.enabled=false",
        // 导出落本地目录（真实实现是 LocalCsvExportStorage）
        "bms.realtime.export-dir=build/realtime-test-exports"
})
@AutoConfigureMockMvc(addFilters = false)
@Sql(scripts = "/realtime-test-schema.sql")
class RealtimeQueryIntegrationTest {

    private static final long PROJECT_ID = 1L;

    private static final long OTHER_PROJECT_ID = 2L;

    private static final long USER_ID = 1001L;

    private static final long LIMITED_USER_ID = 1002L;

    private static final long VISIBLE_SPACE_ID = 10L;

    private static final long HIDDEN_SPACE_ID = 20L;

    private static final long ANALOG_POINT_ID = 9001L;

    private static final long HIDDEN_POINT_ID = 9002L;

    private static final long OTHER_PROJECT_POINT_ID = 9003L;

    private static final long NO_SPACE_POINT_ID = 9004L;

    private static final long DIGITAL_POINT_ID = 9005L;

    private static final Instant FROM = Instant.parse("2025-01-01T00:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockBean
    private TimeSeriesRepository timeSeriesRepository;

    @MockBean
    private RealtimeSnapshotReader snapshotReader;

    @MockBean
    private org.springframework.security.oauth2.jwt.JwtDecoder jwtDecoder;

    @BeforeEach
    void setUp() {
        insertPoint(ANALOG_POINT_ID, PROJECT_ID, VISIBLE_SPACE_ID, "ANALOG", "degC");
        insertPoint(HIDDEN_POINT_ID, PROJECT_ID, HIDDEN_SPACE_ID, "ANALOG", "degC");
        insertPoint(OTHER_PROJECT_POINT_ID, OTHER_PROJECT_ID, VISIBLE_SPACE_ID, "ANALOG", "degC");
        insertPoint(NO_SPACE_POINT_ID, PROJECT_ID, null, "ANALOG", "degC");
        insertPoint(DIGITAL_POINT_ID, PROJECT_ID, VISIBLE_SPACE_ID, "DIGITAL", null);
        TenantContext.set(PROJECT_ID, USER_ID);
        signIn(USER_ID);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
    }

    @Test
    void values_shouldReturnTuplesForAccessiblePointsOnly() throws Exception {
        stubSnapshots(Map.of(
                ANALOG_POINT_ID, new Snapshot(ANALOG_POINT_ID, 21.5D, FROM.toEpochMilli(), 0, FROM.toEpochMilli()),
                HIDDEN_POINT_ID, new Snapshot(HIDDEN_POINT_ID, 22.0D, FROM.toEpochMilli(), 0, FROM.toEpochMilli()),
                OTHER_PROJECT_POINT_ID,
                new Snapshot(OTHER_PROJECT_POINT_ID, 23.0D, FROM.toEpochMilli(), 0, FROM.toEpochMilli())));

        mockMvc.perform(post("/api/v1/rt/values")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("pointIds",
                                List.of("9001", "9002", "9003", "9999")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0][0]").value("9001"))
                .andExpect(jsonPath("$[0][1]").value(FROM.toEpochMilli()))
                .andExpect(jsonPath("$[0][2]").value(21.5D))
                .andExpect(jsonPath("$[0][3]").value(0))
                .andExpect(jsonPath("$[1][0]").value("9002"));

        verify(snapshotReader).read(org.mockito.ArgumentMatchers.argThat(ids ->
                ids.contains(ANALOG_POINT_ID) && ids.contains(HIDDEN_POINT_ID)
                        && !ids.contains(OTHER_PROJECT_POINT_ID)));
    }

    @Test
    void values_whenSpaceLimited_shouldHidePointsOutsideVisibleSpaces() throws Exception {
        signIn(LIMITED_USER_ID);
        stubSnapshots(Map.of(
                ANALOG_POINT_ID, new Snapshot(ANALOG_POINT_ID, 21.5D, FROM.toEpochMilli(), 0, FROM.toEpochMilli()),
                HIDDEN_POINT_ID, new Snapshot(HIDDEN_POINT_ID, 22.0D, FROM.toEpochMilli(), 0, FROM.toEpochMilli()),
                NO_SPACE_POINT_ID, new Snapshot(NO_SPACE_POINT_ID, 23.0D, FROM.toEpochMilli(), 0, FROM.toEpochMilli())));

        mockMvc.perform(post("/api/v1/rt/values")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("pointIds",
                                List.of("9001", "9002", "9004")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0][0]").value("9001"));
    }

    @Test
    void query_whenAutoOverOneYearForAnalog_shouldReturnDailyResolution() throws Exception {
        when(timeSeriesRepository.queryAnalog(eq(ANALOG_POINT_ID), eq(Resolution.DAY_1), anyLong(), anyLong()))
                .thenReturn(List.of(new AnalogBucket(FROM.toEpochMilli(), 23.5D, 20.0D, 26.0D, 21.0D, 25.0D, 12L)));

        mockMvc.perform(post("/api/v1/ts/query")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(queryBody(List.of("9001"), FROM, FROM.plusSeconds(365 * 24 * 3600), "AUTO", null, 2000)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resolution").value("1d"))
                .andExpect(jsonPath("$.series[0].pointId").value("9001"))
                .andExpect(jsonPath("$.series[0].unit").value("degC"))
                .andExpect(jsonPath("$.series[0].data[0][0]").value(FROM.toEpochMilli()))
                .andExpect(jsonPath("$.series[0].data[0][1]").value(23.5D))
                .andExpect(jsonPath("$.series[0].data[0][2]").value(0));

        verify(timeSeriesRepository).queryAnalog(eq(ANALOG_POINT_ID), eq(Resolution.DAY_1), anyLong(), anyLong());
    }

    @Test
    void query_whenRawExceedsMaxPoints_shouldEscalateResolution() throws Exception {
        when(timeSeriesRepository.queryRaw(eq(ANALOG_POINT_ID), eq(PointValueType.ANALOG), anyLong(), anyLong(),
                eq(101)))
                .thenReturn(rawValues(101));
        when(timeSeriesRepository.queryAnalog(eq(ANALOG_POINT_ID), eq(Resolution.MINUTE_15), anyLong(), anyLong()))
                .thenReturn(List.of(new AnalogBucket(FROM.toEpochMilli(), 22.0D, 21.0D, 23.0D, 21.0D, 23.0D, 8L)));

        mockMvc.perform(post("/api/v1/ts/query")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(queryBody(List.of("9001"), FROM, FROM.plusSeconds(6 * 3600), "RAW", null, 100)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resolution").value("15m"))
                .andExpect(jsonPath("$.series[0].data[0][1]").value(22.0D));

        verify(timeSeriesRepository).queryAnalog(eq(ANALOG_POINT_ID), eq(Resolution.MINUTE_15), anyLong(), anyLong());
    }

    @Test
    void query_whenAggIsMax_shouldUseBucketMax() throws Exception {
        when(timeSeriesRepository.queryAnalog(eq(ANALOG_POINT_ID), eq(Resolution.HOUR_1), anyLong(), anyLong()))
                .thenReturn(List.of(new AnalogBucket(FROM.toEpochMilli(), 1.0D, 0.5D, 9.0D, 0.5D, 1.0D, 30L)));

        mockMvc.perform(post("/api/v1/ts/query")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(queryBody(List.of("9001"), FROM, FROM.plusSeconds(24 * 3600), "1h", "MAX", 2000)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resolution").value("1h"))
                .andExpect(jsonPath("$.series[0].data[0][1]").value(9.0D));
    }

    @Test
    void query_whenDigitalPointRequestsOneMinute_shouldFallBackTo15Minutes() throws Exception {
        when(timeSeriesRepository.queryDigital(eq(DIGITAL_POINT_ID), eq(Resolution.MINUTE_15), anyLong(), anyLong()))
                .thenReturn(List.of(new DigitalBucket(FROM.toEpochMilli(), 1, 3)));

        mockMvc.perform(post("/api/v1/ts/query")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(queryBody(List.of("9005"), FROM, FROM.plusSeconds(3600), "1m", null, 2000)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resolution").value("15m"))
                .andExpect(jsonPath("$.series[0].data[0][1]").value(1.0D));

        verify(timeSeriesRepository).queryDigital(eq(DIGITAL_POINT_ID), eq(Resolution.MINUTE_15), anyLong(), anyLong());
    }

    @Test
    void query_whenFromIsNotBeforeTo_shouldReturn422() throws Exception {
        mockMvc.perform(post("/api/v1/ts/query")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(queryBody(List.of("9001"), FROM, FROM, "AUTO", null, 2000)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("RT-001"));
    }

    @Test
    void query_whenResolutionIsUnknown_shouldReturn422() throws Exception {
        mockMvc.perform(post("/api/v1/ts/query")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(queryBody(List.of("9001"), FROM, FROM.plusSeconds(3600), "5m", null, 2000)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("RT-002"));
    }

    @Test
    void export_shouldWriteCsvAndMarkTaskSucceeded() throws Exception {
        when(timeSeriesRepository.queryAnalog(eq(ANALOG_POINT_ID), eq(Resolution.HOUR_1), anyLong(), anyLong()))
                .thenReturn(List.of(
                        new AnalogBucket(FROM.toEpochMilli(), 21.0D, 20.0D, 22.0D, 20.0D, 22.0D, 30L),
                        new AnalogBucket(FROM.plusSeconds(3600).toEpochMilli(), 24.0D, 23.0D, 25.0D, 23.0D, 25.0D, 30L)));

        String body = mockMvc.perform(post("/api/v1/ts/export")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(queryBody(List.of("9001"), FROM, FROM.plusSeconds(24 * 3600), "1h", null, 2000)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.taskId").isNotEmpty())
                .andReturn().getResponse().getContentAsString();

        long taskId = Long.parseLong(objectMapper.readTree(body).path("taskId").asText());
        String status = awaitTaskStatus(taskId);
        assertThat(status).isEqualTo("SUCCESS");

        String taskResult = jdbcTemplate.queryForObject(
                "SELECT CAST(result AS VARCHAR) FROM async_task WHERE id = ?", String.class, taskId);
        assertThat(taskResult).contains("\"rows\":2");

        String fileName = objectMapper.readTree(taskResult).path("fileName").asText();
        String csv = java.nio.file.Files.readString(
                java.nio.file.Path.of("build/realtime-test-exports", Long.toString(PROJECT_ID), fileName));
        assertThat(csv.lines().toList()).containsExactly(
                "pointId,unit,ts,value,quality",
                "9001,degC," + FROM.toEpochMilli() + ",21.0,0",
                "9001,degC," + (FROM.toEpochMilli() + 3_600_000L) + ",24.0,0");
    }

    /** Redis 只会返回被请求的键，这里按同样的语义生成快照。 */
    private void stubSnapshots(Map<Long, Snapshot> values) {
        when(snapshotReader.read(any())).thenAnswer(invocation -> {
            java.util.Collection<Long> ids = invocation.getArgument(0);
            return values.entrySet().stream()
                    .filter(entry -> ids.contains(entry.getKey()))
                    .collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        });
    }

    private String awaitTaskStatus(long taskId) throws InterruptedException {
        for (int attempt = 0; attempt < 50; attempt++) {
            String status = jdbcTemplate.queryForObject(
                    "SELECT status FROM async_task WHERE id = ?", String.class, taskId);
            if ("SUCCESS".equals(status) || "FAILED".equals(status)) {
                return status;
            }
            Thread.sleep(100L);
        }
        return jdbcTemplate.queryForObject("SELECT status FROM async_task WHERE id = ?", String.class, taskId);
    }

    private String queryBody(List<String> pointIds, Instant from, Instant to, String resolution, String agg,
            Integer maxPoints) throws Exception {
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("pointIds", pointIds);
        body.put("from", from.toString());
        body.put("to", to.toString());
        body.put("resolution", resolution);
        if (agg != null) {
            body.put("agg", agg);
        }
        body.put("maxPoints", maxPoints);
        return objectMapper.writeValueAsString(body);
    }

    private static List<TsValue> rawValues(int count) {
        long start = FROM.toEpochMilli();
        return IntStream.range(0, count)
                .mapToObj(index -> new TsValue(start + index * 1000L, 20.0D + index, 0, start + index * 1000L))
                .toList();
    }

    private void insertPoint(long id, long projectId, Long spaceId, String valueType, String unit) {
        jdbcTemplate.update("INSERT INTO point (id, project_id, code, name, space_id, source_type, value_type, "
                        + "unit, enabled, version, deleted) VALUES (?, ?, ?, ?, ?, 'FIELD', ?, ?, TRUE, 0, FALSE)",
                id, projectId, "P" + id, "P" + id, spaceId, valueType, unit);
    }

    private void signIn(long userId) {
        Instant now = Instant.now();
        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "HS256")
                .subject(Long.toString(userId))
                .issuedAt(now)
                .expiresAt(now.plusSeconds(600))
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt,
                List.of(new SimpleGrantedAuthority("rt:value:read")), "test"));
    }

    /** 只加载实时查询模块与公共基础组件；时序库与 Redis 用 Mock 替换，数据权限用测试替身。 */
    @SpringBootApplication(scanBasePackages = "com.bms.platform.realtime")
    @MapperScan({"com.bms.platform.asset.infra.mapper", "com.bms.platform.shared.asynctask"})
    @EnableMethodSecurity
    @Import({SharedConfig.class, MybatisPlusConfig.class, GlobalExceptionHandler.class,
            IdempotencyKeyFilter.class, TraceIdFilter.class, TenantContextFilter.class,
            AssetPointLookup.class, AsyncTaskService.class})
    static class TestApplication {

        @Bean
        DataScopeService dataScopeService() {
            return new DataScopeService() {

                @Override
                public Set<Long> accessibleProjectIds(long userId) {
                    return Set.of(PROJECT_ID, OTHER_PROJECT_ID);
                }

                @Override
                public boolean canAccessProject(long userId, long projectId) {
                    return projectId == PROJECT_ID || projectId == OTHER_PROJECT_ID;
                }

                @Override
                public boolean canAccessWholeProject(long userId, long projectId) {
                    return userId != LIMITED_USER_ID;
                }

                @Override
                public Set<Long> visibleSpaceRoots(long userId, long projectId) {
                    return userId == LIMITED_USER_ID ? Set.of(VISIBLE_SPACE_ID) : Set.of();
                }

                @Override
                public boolean isSpaceVisible(long userId, long projectId, long spaceId) {
                    return userId != LIMITED_USER_ID || spaceId == VISIBLE_SPACE_ID;
                }
            };
        }

        /** 数据权限限定到 VISIBLE_SPACE_ID 子树（空间树本身由 M02 的测试覆盖）。 */
        @Bean
        SpaceVisibilityLookup spaceVisibilityLookup() {
            return projectId -> List.of(VISIBLE_SPACE_ID);
        }
    }
}
