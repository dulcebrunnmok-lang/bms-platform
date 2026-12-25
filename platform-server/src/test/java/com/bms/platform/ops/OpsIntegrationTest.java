package com.bms.platform.ops;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bms.platform.asset.api.GatewayHealthLookup;
import com.bms.platform.iam.api.DataScopeService;
import com.bms.platform.iam.web.IamSecurityExceptionHandler;
import com.bms.platform.ops.api.OpsPermissionCodes;
import com.bms.platform.ops.app.GatewayRuntimeStatusSource;
import com.bms.platform.ops.app.OpsGatewayService;
import com.bms.platform.ops.app.OpsHealthService;
import com.bms.platform.ops.app.OpsQualityService;
import com.bms.platform.ops.app.PointQualitySampler;
import com.bms.platform.ops.web.OpsController;
import com.bms.platform.shared.asynctask.AsyncTaskService;
import com.bms.platform.shared.config.SharedConfig;
import com.bms.platform.shared.error.GlobalExceptionHandler;
import com.bms.platform.shared.mybatis.MybatisPlusConfig;
import com.bms.platform.shared.tenant.TenantContext;
import com.bms.platform.shared.web.TenantContextFilter;
import com.bms.platform.shared.web.TraceIdFilter;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;

/** T62 验收：网关状态（离线即时反映）、采集质量、服务健康、Grafana JSON 与权限。 */
@SpringBootTest(classes = OpsIntegrationTest.TestApplication.class, properties = {
        "spring.datasource.url=jdbc:h2:mem:bms_ops;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.sql.init.mode=never",
        "spring.flyway.enabled=false"
})
@AutoConfigureMockMvc(addFilters = false)
@Sql(scripts = "/ops-test-schema.sql")
class OpsIntegrationTest {

    private static final long PROJECT_ID = 1L;

    private static final long USER_ID = 3001L;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        TenantContext.set(PROJECT_ID, USER_ID);
        FakeRuntime.online = true;
        signIn(USER_ID, OpsPermissionCodes.GATEWAY_READ, OpsPermissionCodes.QUALITY_READ,
                OpsPermissionCodes.HEALTH_READ);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
    }

    /** 验收：网关状态包含配置版本、时钟偏差、积压与通道；离线状态在下一次轮询立即反映。 */
    @Test
    void gatewaysShouldExposeRuntimeStatusAndOfflineImmediately() throws Exception {
        mockMvc.perform(get("/api/v1/ops/gateways"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].online").value(true))
                .andExpect(jsonPath("$[0].clockOffsetMs").value(2300))
                .andExpect(jsonPath("$[0].backlog").value(12))
                .andExpect(jsonPath("$[0].channels[0].state").value("FAILED"))
                .andExpect(jsonPath("$[1].online").value(false))
                .andExpect(jsonPath("$.length()").value(2));

        FakeRuntime.online = false;
        mockMvc.perform(get("/api/v1/ops/gateways").param("online", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(get("/api/v1/ops/gateways").param("online", "false"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
    }

    /** 采集质量：质量位统计与网关在线率。 */
    @Test
    void dataQualityShouldAggregateQualityBits() throws Exception {
        mockMvc.perform(get("/api/v1/ops/data-quality")
                        .param("from", "2026-03-01T00:00:00Z")
                        .param("to", "2026-03-01T01:00:00Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalPoints").value(100))
                .andExpect(jsonPath("$.stalePoints").value(3))
                .andExpect(jsonPath("$.commFailPoints").value(2))
                .andExpect(jsonPath("$.outOfRangePoints").value(1))
                .andExpect(jsonPath("$.onlineRate").value(0.5));
    }

    /** 服务健康：平台自身与数据库可用；AI 未配置探活时为 DEGRADED。 */
    @Test
    void healthShouldListServicesWithoutFailingOnRedisOrAi() throws Exception {
        String body = mockMvc.perform(get("/api/v1/ops/health"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<Map<String, Object>> services = com.jayway.jsonpath.JsonPath.read(body, "$");
        assertThat(services).anySatisfy(service -> {
            assertThat(service.get("service")).isEqualTo("platform-server");
            assertThat(service.get("status")).isEqualTo("UP");
        });
        assertThat(services).anySatisfy(service -> {
            assertThat(service.get("service")).isEqualTo("postgresql");
            assertThat(service.get("status")).isEqualTo("UP");
        });
        assertThat(services).anySatisfy(service -> {
            assertThat(service.get("service")).isEqualTo("analytics-service");
            assertThat(service.get("status")).isEqualTo("DEGRADED");
        });
    }

    /** Grafana 看板 JSON 可下载。 */
    @Test
    void grafanaDashboardShouldBeServedFromClasspath() throws Exception {
        mockMvc.perform(get("/api/v1/ops/grafana-dashboard"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("BMS 运维总览"))
                .andExpect(jsonPath("$.refresh").value("30s"));
    }

    /** 异步任务查询：Q 报表生成后可按 taskId 查看进度。 */
    @Test
    void taskShouldBeReadable() throws Exception {
        jdbcTemplate.update("INSERT INTO async_task (id, project_id, type, status, progress) "
                + "VALUES (9001, 1, 'REPORT_GENERATE', 'SUCCESS', 1.0)");
        mockMvc.perform(get("/api/v1/tasks/9001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.taskId").value("9001"))
                .andExpect(jsonPath("$.status").value("SUCCESS"));
    }

    /** 权限：缺少运维权限时 403。 */
    @Test
    void opsShouldBeForbiddenWithoutPermission() throws Exception {
        signIn(USER_ID);
        mockMvc.perform(get("/api/v1/ops/gateways")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/ops/health")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/tasks/9001")).andExpect(status().isForbidden());
    }

    private void signIn(long userId, String... permissions) {
        Instant now = Instant.now();
        Jwt jwt = Jwt.withTokenValue("test-token").header("alg", "HS256")
                .subject(Long.toString(userId)).issuedAt(now).expiresAt(now.plusSeconds(600)).build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt,
                java.util.Arrays.stream(permissions).map(SimpleGrantedAuthority::new).toList(), "test"));
    }

    static class FakeRuntime implements GatewayRuntimeStatusSource {

        static boolean online = true;

        @Override
        public GatewayRuntimeStatus current(long gatewayId) {
            if (gatewayId == 11L) {
                return new GatewayRuntimeStatus(online, 2300L, 12, "2.1.0", 7L,
                        List.of(Map.of("id", 1, "state", "FAILED", "devFail", 1)),
                        OffsetDateTime.of(2026, 3, 1, 1, 0, 0, 0, ZoneOffset.UTC));
            }
            return new GatewayRuntimeStatus(false, -100L, 0, "2.0.0", 3L, List.of(),
                    OffsetDateTime.of(2026, 2, 28, 1, 0, 0, 0, ZoneOffset.UTC));
        }
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @MapperScan("com.bms.platform.shared.asynctask")
    @EnableMethodSecurity
    @Import({SharedConfig.class, MybatisPlusConfig.class, GlobalExceptionHandler.class,
            IamSecurityExceptionHandler.class, TraceIdFilter.class, TenantContextFilter.class,
            OpsController.class, OpsGatewayService.class, OpsQualityService.class,
            OpsHealthService.class, AsyncTaskService.class})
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
        GatewayHealthLookup gatewayHealthLookup() {
            return new GatewayHealthLookup() {

                @Override
                public List<GatewayHealth> list(long projectId) {
                    return List.of(
                            new GatewayHealth(11L, "GW-1", "一号网关", true, 8L, 7L, "2.1.0",
                                    OffsetDateTime.of(2026, 3, 1, 1, 0, 0, 0, ZoneOffset.UTC)),
                            new GatewayHealth(12L, "GW-2", "二号网关", true, 4L, 3L, "2.0.0",
                                    OffsetDateTime.of(2026, 2, 28, 1, 0, 0, 0, ZoneOffset.UTC)));
                }

                @Override
                public Map<Long, Long> pointCountsByGateway(long projectId,
                        java.util.Collection<Long> gatewayIds) {
                    return Map.of(11L, 60L, 12L, 40L);
                }

                @Override
                public List<Long> pointIdsOfGateway(long projectId, long gatewayId) {
                    return List.of(1L, 2L);
                }
            };
        }

        @Bean
        GatewayRuntimeStatusSource gatewayRuntimeStatusSource() {
            return new FakeRuntime();
        }

        @Bean
        PointQualitySampler pointQualitySampler() {
            return (projectId, gatewayId) -> new PointQualitySampler.QualitySample(100, 3, 2, 1,
                    OffsetDateTime.now(ZoneOffset.UTC));
        }
    }
}
