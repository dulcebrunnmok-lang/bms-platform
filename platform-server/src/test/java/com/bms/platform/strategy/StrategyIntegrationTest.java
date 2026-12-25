package com.bms.platform.strategy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bms.platform.asset.api.ProjectLookup;
import com.bms.platform.iam.api.AuditTrail;
import com.bms.platform.iam.api.DataScopeService;
import com.bms.platform.iam.api.ProjectMemberLookup;
import com.bms.platform.iam.web.IamSecurityExceptionHandler;
import com.bms.platform.shared.config.SharedConfig;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.error.GlobalExceptionHandler;
import com.bms.platform.shared.mybatis.MybatisPlusConfig;
import com.bms.platform.shared.tenant.TenantContext;
import com.bms.platform.shared.web.IdempotencyKeyFilter;
import com.bms.platform.shared.web.TenantContextFilter;
import com.bms.platform.shared.web.TraceIdFilter;
import com.bms.platform.strategy.api.StrategyErrorCode;
import com.bms.platform.strategy.api.StrategyPermissionCodes;
import com.bms.platform.strategy.app.CalendarService;
import com.bms.platform.strategy.app.SceneService;
import com.bms.platform.strategy.app.ScheduleService;
import com.bms.platform.strategy.app.SceneCommandGateway;
import com.bms.platform.strategy.app.StrategyAccessGuard;
import com.bms.platform.strategy.app.StrategyActionRunner;
import com.bms.platform.strategy.app.StrategyExecutionService;
import com.bms.platform.strategy.app.StrategyLock;
import com.bms.platform.strategy.app.StrategyScheduler;
import com.bms.platform.strategy.app.TriggerSource;
import com.bms.platform.strategy.infra.StrategyProperties;
import com.bms.platform.strategy.web.CalendarController;
import com.bms.platform.strategy.web.SceneController;
import com.bms.platform.strategy.web.ScheduleController;
import com.bms.platform.strategy.web.StrategyExecutionController;
import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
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

/**
 * T60 验收（H2 + MockMvc）：日程预览、场景顺序执行与失败策略、创建人失效自动停用、
 * 调度去重；所有动作均通过 {@link SceneCommandGateway}（M06）下发。
 */
@SpringBootTest(classes = StrategyIntegrationTest.TestApplication.class, properties = {
        "spring.datasource.url=jdbc:h2:mem:bms_strategy;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.sql.init.mode=never",
        "spring.flyway.enabled=false"
})
@AutoConfigureMockMvc(addFilters = false)
@Sql(scripts = "/strategy-test-schema.sql")
class StrategyIntegrationTest {

    private static final long PROJECT_ID = 1L;

    private static final long USER_ID = 1001L;

    private static final Set<Long> MEMBERS = ConcurrentHashMap.newKeySet();

    private static final FakeGateway GATEWAY = new FakeGateway();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private StrategyScheduler scheduler;

    @BeforeEach
    void setUp() {
        TenantContext.set(PROJECT_ID, USER_ID);
        signIn(USER_ID, StrategyPermissionCodes.SCHEDULE_READ, StrategyPermissionCodes.SCHEDULE_WRITE,
                StrategyPermissionCodes.CALENDAR_READ, StrategyPermissionCodes.CALENDAR_WRITE,
                StrategyPermissionCodes.SCENE_READ, StrategyPermissionCodes.SCENE_WRITE,
                StrategyPermissionCodes.SCENE_EXECUTE);
        MEMBERS.clear();
        MEMBERS.add(USER_ID);
        GATEWAY.reset();
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
    }

    /** 验收：节假日日历与例外日覆盖周计划，预览 7 天并标记 skipped。 */
    @Test
    void previewShouldRespectCalendarHolidayAndExceptionDay() throws Exception {
        long calendarId = createCalendar("2026 节假日", "[{\"date\":\"2026-03-02\",\"name\":\"测试假日\"}]");
        long scheduleId = createSchedule("工作日送风", calendarId, null);

        mockMvc.perform(get("/api/v1/schedules/" + scheduleId + "/preview").param("from", "2026-03-02"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(7))
                .andExpect(jsonPath("$[0].skipped").value(true))
                .andExpect(jsonPath("$[0].at").value("2026-03-02T01:00:00Z"))
                .andExpect(jsonPath("$[1].skipped").value(false));

        String updated = mockMvc.perform(put("/api/v1/schedules/" + scheduleId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"工作日送风\",\"calendarId\":" + calendarId + ","
                                + "\"enabled\":true,\"slots\":" + everyDaySlot()
                                + ",\"exceptions\":[{\"date\":\"2026-03-03\",\"skip\":true}],"
                                + "\"version\":0}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat((Integer) JsonPath.read(updated, "$.version")).isEqualTo(1);

        mockMvc.perform(get("/api/v1/schedules/" + scheduleId + "/preview").param("from", "2026-03-02"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(7))
                .andExpect(jsonPath("$[1].skipped").value(true))
                .andExpect(jsonPath("$[1].at").value("2026-03-02T16:00:00Z"));
    }

    /** 验收：场景按顺序执行；STOP 立即停止，CONTINUE 继续并汇总为 PARTIAL。 */
    @Test
    void sceneExecutionShouldFollowOrderAndFailureStrategy() throws Exception {
        long stopScene = createScene("停机场景", "STOP", 0,
                "[{\"pointId\":9001,\"value\":true},{\"pointId\":9002,\"value\":0}]");
        GATEWAY.failPoint = 9002L;
        long stopExecution = executeScene(stopScene);
        String stopBody = awaitFinished(stopExecution);
        assertThat((String) JsonPath.read(stopBody, "$.status")).isEqualTo("FAILED");
        assertThat((Integer) JsonPath.read(stopBody, "$.succeeded")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(stopBody, "$.failed")).isEqualTo(1);
        assertThat(GATEWAY.calls).containsExactly(9001L);

        GATEWAY.reset();
        GATEWAY.failPoint = 9002L;
        long continueScene = createScene("继续场景", "CONTINUE", 0,
                "[{\"pointId\":9001,\"value\":true},{\"pointId\":9002,\"value\":0},"
                        + "{\"pointId\":9003,\"value\":16.5}]");
        long continueExecution = executeScene(continueScene);
        String continueBody = awaitFinished(continueExecution);
        assertThat((String) JsonPath.read(continueBody, "$.status")).isEqualTo("PARTIAL");
        assertThat((Integer) JsonPath.read(continueBody, "$.succeeded")).isEqualTo(2);
        assertThat((Integer) JsonPath.read(continueBody, "$.failed")).isEqualTo(1);
        assertThat(GATEWAY.calls).containsExactly(9001L, 9003L);
        assertThat(GATEWAY.sources).containsOnly(TriggerSource.SCENE);
        assertThat(GATEWAY.values).containsExactly(true, 16.5);
    }

    /** control-safety 8.1：创建人失去项目权限后，场景自动停用并拒绝执行。 */
    @Test
    void executeShouldRejectWhenCreatorNoLongerMember() throws Exception {
        long sceneId = createScene("失效创建人", "STOP", 0, "[{\"pointId\":9001,\"value\":true}]");
        MEMBERS.remove(USER_ID);

        mockMvc.perform(post("/api/v1/scenes/" + sceneId + ":execute")
                        .header("Idempotency-Key", "exec-inactive-creator"))
                .andExpect(status().isUnprocessableEntity());

        Boolean enabled = jdbcTemplate.queryForObject(
                "SELECT enabled FROM scene WHERE id = ?", Boolean.class, sceneId);
        assertThat(enabled).isFalse();
        Integer records = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM strategy_execution WHERE scene_id = ? AND status = 'FAILED'",
                Integer.class, sceneId);
        assertThat(records).isEqualTo(1);
        assertThat(GATEWAY.calls).isEmpty();
    }

    /** 验收：日程到点触发一次（同一分钟重复 tick 不重复下发），节假日跳过。 */
    @Test
    void schedulerShouldRunDueScheduleOnceAndSkipHoliday() throws Exception {
        long scheduleId = createSchedule("每天九点", null, null);
        Instant due = Instant.parse("2026-03-02T01:00:00Z");

        scheduler.runAt(due);
        scheduler.runAt(due);
        assertThat(GATEWAY.calls).containsExactly(9001L);
        assertThat(GATEWAY.sources).containsOnly(TriggerSource.SCHEDULE);
        Integer executed = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM strategy_execution WHERE schedule_id = ? AND trigger_type = 'SCHEDULE'",
                Integer.class, scheduleId);
        assertThat(executed).isEqualTo(1);

        long calendarId = createCalendar("2026 节假日", "[{\"date\":\"2026-03-03\"}]");
        mockMvc.perform(put("/api/v1/schedules/" + scheduleId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"每天九点\",\"calendarId\":" + calendarId + ","
                                + "\"enabled\":true,\"slots\":" + everyDaySlot() + ",\"version\":0}"))
                .andExpect(status().isOk());
        GATEWAY.reset();
        scheduler.runAt(Instant.parse("2026-03-03T01:00:00Z"));
        assertThat(GATEWAY.calls).isEmpty();
    }

    /** 权限：缺少策略权限时列表返回 403。 */
    @Test
    void listShouldBeForbiddenWithoutPermission() throws Exception {
        signIn(USER_ID);
        mockMvc.perform(get("/api/v1/scenes")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/schedules")).andExpect(status().isForbidden());
    }

    private long createCalendar(String name, String holidaysJson) throws Exception {
        String body = mockMvc.perform(post("/api/v1/calendars")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\",\"holidays\":" + holidaysJson + "}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return Long.parseLong(JsonPath.read(body, "$.id").toString());
    }

    private long createSchedule(String name, Long calendarId, String exceptionsJson) throws Exception {
        String body = mockMvc.perform(post("/api/v1/schedules")
                        .header("Idempotency-Key", "schedule-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\","
                                + (calendarId == null ? "" : "\"calendarId\":" + calendarId + ",")
                                + "\"enabled\":true,\"slots\":" + everyDaySlot()
                                + (exceptionsJson == null ? "" : ",\"exceptions\":" + exceptionsJson)
                                + "}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.enabled").value(true))
                .andReturn().getResponse().getContentAsString();
        return Long.parseLong(JsonPath.read(body, "$.id").toString());
    }

    private long createScene(String name, String failureStrategy, int intervalS, String actionsJson)
            throws Exception {
        String body = mockMvc.perform(post("/api/v1/scenes")
                        .header("Idempotency-Key", "scene-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\",\"intervalS\":" + intervalS
                                + ",\"failureStrategy\":\"" + failureStrategy + "\","
                                + "\"actions\":" + actionsJson + "}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.failureStrategy").value(failureStrategy))
                .andReturn().getResponse().getContentAsString();
        return Long.parseLong(JsonPath.read(body, "$.id").toString());
    }

    private long executeScene(long sceneId) throws Exception {
        String body = mockMvc.perform(post("/api/v1/scenes/" + sceneId + ":execute")
                        .header("Idempotency-Key", "exec-" + UUID.randomUUID()))
                .andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        return Long.parseLong(JsonPath.read(body, "$.executionId").toString());
    }

    private String awaitFinished(long executionId) throws Exception {
        for (int attempt = 0; attempt < 100; attempt += 1) {
            String body = mockMvc.perform(get("/api/v1/strategy-executions/" + executionId))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            if (!"RUNNING".equals(JsonPath.read(body, "$.status"))) {
                return body;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("执行未在预期时间内结束：" + executionId);
    }

    private static String everyDaySlot() {
        return "[{\"daysOfWeek\":[1,2,3,4,5,6,7],\"time\":\"09:00\","
                + "\"actions\":[{\"pointId\":9001,\"value\":1}]}]";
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

    static class FakeGateway implements SceneCommandGateway {

        final List<Long> calls = Collections.synchronizedList(new ArrayList<>());

        final List<Object> values = Collections.synchronizedList(new ArrayList<>());

        final List<TriggerSource> sources = Collections.synchronizedList(new ArrayList<>());

        volatile Long failPoint;

        @Override
        public void write(long projectId, long userId, long pointId, Object value,
                TriggerSource source, String reason) {
            if (failPoint != null && failPoint == pointId) {
                throw new BizException(StrategyErrorCode.EXECUTION_REJECTED, "控制校验未通过：测试注入");
            }
            calls.add(pointId);
            values.add(value);
            sources.add(source);
        }

        void reset() {
            calls.clear();
            values.clear();
            sources.clear();
            failPoint = null;
        }
    }

    static class MemoryLock implements StrategyLock {

        private final Set<String> keys = ConcurrentHashMap.newKeySet();

        @Override
        public String tryLock(String key, Duration ttl) {
            return keys.add(key) ? UUID.randomUUID().toString() : null;
        }

        @Override
        public void unlock(String key, String token) {
            keys.remove(key);
        }
    }

    @org.springframework.boot.SpringBootConfiguration
    @EnableAutoConfiguration
    @MapperScan("com.bms.platform.strategy.infra.mapper")
    @EnableConfigurationProperties(StrategyProperties.class)
    @EnableMethodSecurity
    @Import({SharedConfig.class, MybatisPlusConfig.class, GlobalExceptionHandler.class,
            IamSecurityExceptionHandler.class, IdempotencyKeyFilter.class, TraceIdFilter.class,
            TenantContextFilter.class, CalendarController.class, ScheduleController.class,
            SceneController.class, StrategyExecutionController.class, CalendarService.class,
            ScheduleService.class, SceneService.class, StrategyExecutionService.class,
            StrategyActionRunner.class, StrategyAccessGuard.class, StrategyScheduler.class})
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
        ProjectMemberLookup projectMemberLookup() {
            return projectId -> List.copyOf(MEMBERS);
        }

        @Bean
        SceneCommandGateway sceneCommandGateway() {
            return GATEWAY;
        }

        @Bean
        StrategyLock strategyLock() {
            return new MemoryLock();
        }

        @Bean(name = "strategyExecutor", destroyMethod = "")
        ExecutorService strategyExecutor() {
            return new java.util.concurrent.AbstractExecutorService() {

                @Override
                public void shutdown() {
                }

                @Override
                public List<Runnable> shutdownNow() {
                    return List.of();
                }

                @Override
                public boolean isShutdown() {
                    return false;
                }

                @Override
                public boolean isTerminated() {
                    return false;
                }

                @Override
                public boolean awaitTermination(long timeout, java.util.concurrent.TimeUnit unit) {
                    return true;
                }

                @Override
                public void execute(Runnable command) {
                    command.run();
                }
            };
        }
    }
}
