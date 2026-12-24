package com.bms.platform.control;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bms.platform.asset.api.ControlPointLookup;
import com.bms.platform.asset.api.ControlPointRef;
import com.bms.platform.control.api.ControlPermissionCodes;
import com.bms.platform.control.app.CommandAckService;
import com.bms.platform.control.app.CommandLock;
import com.bms.platform.control.app.CommandRateLimiter;
import com.bms.platform.control.app.CommandStatusNotifier;
import com.bms.platform.control.app.CommandTimeoutService;
import com.bms.platform.control.app.ConfirmTokenPayload;
import com.bms.platform.control.app.ConfirmTokenStore;
import com.bms.platform.control.app.GatewayStatusLookup;
import com.bms.platform.control.app.MqttPublisher;
import com.bms.platform.control.app.RateLimitDecision;
import com.bms.platform.control.domain.RateLimits;
import com.bms.platform.iam.api.AuditTrail;
import com.bms.platform.iam.api.DataScopeService;
import com.bms.platform.iam.web.IamSecurityExceptionHandler;
import com.bms.platform.realtime.api.CurrentValue;
import com.bms.platform.realtime.api.CurrentValueLookup;
import com.bms.platform.shared.config.SharedConfig;
import com.bms.platform.shared.error.GlobalExceptionHandler;
import com.bms.platform.shared.mybatis.MybatisPlusConfig;
import com.bms.platform.shared.tenant.TenantContext;
import com.bms.platform.shared.web.IdempotencyKeyFilter;
import com.bms.platform.shared.web.TenantContextFilter;
import com.bms.platform.shared.web.TraceIdFilter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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
import org.springframework.test.web.servlet.MvcResult;

/**
 * T30 验收（H2 + MockMvc + Mock Redis/MQTT/asset 查询）：覆盖 control-safety.md 第 10 节。
 */
@SpringBootTest(classes = ControlCommandIntegrationTest.TestApplication.class, properties = {
        "spring.datasource.url=jdbc:h2:mem:bms_control;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.sql.init.mode=never",
        "spring.flyway.enabled=false",
        "bms.control.mqtt.enabled=false",
        "bms.control.timeout-scan-interval-ms=3600000"
})
@AutoConfigureMockMvc(addFilters = false)
@Sql(scripts = "/control-test-schema.sql")
class ControlCommandIntegrationTest {

    private static final long PROJECT_ID = 1L;

    private static final long USER_ID = 1001L;

    private static final long LIMITED_USER_ID = 1002L;

    private static final long READ_ONLY_USER_ID = 1003L;

    private static final long POINT_ID = 9001L;

    private static final long EQUIP_ID = 700L;

    private static final long GATEWAY_ID = 500L;

    private static final long VISIBLE_SPACE_ID = 10L;

    private static final long HIDDEN_SPACE_ID = 20L;

    private static final long INTERLOCK_POINT_ID = 100050L;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private CommandAckService ackService;

    @Autowired
    private CommandTimeoutService timeoutService;

    @MockBean
    private CommandLock commandLock;

    @MockBean
    private CommandRateLimiter rateLimiter;

    @MockBean
    private ConfirmTokenStore confirmTokenStore;

    @MockBean
    private GatewayStatusLookup gatewayStatusLookup;

    @MockBean
    private MqttPublisher mqttPublisher;

    @MockBean
    private CurrentValueLookup currentValueLookup;

    @MockBean
    private ControlPointLookup pointLookup;

    @MockBean
    private AuditTrail auditTrail;

    @MockBean
    private CommandStatusNotifier statusNotifier;

    private ControlPointRef point;

    @BeforeEach
    void setUp() {
        TenantContext.set(PROJECT_ID, USER_ID);
        signIn(USER_ID, ControlPermissionCodes.COMMAND_EXECUTE, ControlPermissionCodes.COMMAND_READ,
                ControlPermissionCodes.SETTING_READ, ControlPermissionCodes.SETTING_WRITE);
        point = point(Map.of(
                "level", "L2",
                "min", 16,
                "max", 30,
                "step", 0.5));
        when(pointLookup.find(anyLong(), anyLong())).thenAnswer(invocation -> {
            long projectId = invocation.getArgument(0);
            long pointId = invocation.getArgument(1);
            return projectId == PROJECT_ID && pointId == POINT_ID ? Optional.of(point) : Optional.empty();
        });
        when(gatewayStatusLookup.isOnline(GATEWAY_ID)).thenReturn(true);
        when(commandLock.tryLock(anyLong(), anyLong(), anyLong(), any())).thenReturn(true);
        when(commandLock.isLocked(anyLong(), anyLong())).thenReturn(false);
        when(rateLimiter.acquire(anyLong(), anyLong(), anyLong(), anyInt(), any(RateLimits.class)))
                .thenReturn(RateLimitDecision.allow());
        when(rateLimiter.peek(anyLong(), anyLong(), anyLong(), anyInt(), any(RateLimits.class)))
                .thenReturn(RateLimitDecision.allow());
        when(currentValueLookup.read(any())).thenReturn(Map.of(
                POINT_ID, new CurrentValue(POINT_ID, 22.0D, 0, Instant.now().toEpochMilli()),
                INTERLOCK_POINT_ID, new CurrentValue(INTERLOCK_POINT_ID, 1D, 0, Instant.now().toEpochMilli())));
        when(confirmTokenStore.issue(any(ConfirmTokenPayload.class), any())).thenReturn("token-1");
        when(confirmTokenStore.consume("token-1")).thenReturn(Optional.of(token(22.5D)));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
    }

    // ---------- 第 1~10 步：预校验 ----------

    @Test
    void prepare_whenAllChecksPass_shouldReturnChecksAndConfirmToken() throws Exception {
        mockMvc.perform(post("/api/v1/control/commands:prepare")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("pointId", "9001", "value", 22.5))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.allowed").value(true))
                .andExpect(jsonPath("$.pointId").value("9001"))
                .andExpect(jsonPath("$.level").value("L2"))
                .andExpect(jsonPath("$.requiresConfirm").value(true))
                .andExpect(jsonPath("$.confirmToken").value("token-1"))
                .andExpect(jsonPath("$.currentValue").value(22.0D))
                .andExpect(jsonPath("$.checks.length()").value(10))
                .andExpect(jsonPath("$.checks[0].step").value(1))
                .andExpect(jsonPath("$.checks[9].step").value(10))
                .andExpect(jsonPath("$.checks[9].passed").value(true));
    }

    @Test
    void prepare_whenControlSwitchOff_shouldRejectAtStepOne() throws Exception {
        insertSettings(false);

        mockMvc.perform(post("/api/v1/control/commands:prepare")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("pointId", "9001", "value", 22.5))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.allowed").value(false))
                .andExpect(jsonPath("$.checks.length()").value(1))
                .andExpect(jsonPath("$.checks[0].code").value("CTL-001"));
    }

    // ---------- 第 11 步与下发 ----------

    @Test
    void execute_whenPointNotWritable_shouldRejectEvenForAdminAndRecord() throws Exception {
        point = point(Map.of("level", "L1"), false);

        executeExpecting(Map.of("pointId", "9001", "value", 22.5), 422, "CTL-002");
        assertThat(rejectedCount()).isEqualTo(1);
    }

    @Test
    void execute_whenSourceIsAi_shouldRejectAtStepThree() throws Exception {
        executeExpecting(Map.of("pointId", "9001", "value", 22.5, "source", "AI"), 422, "CTL-003");
    }

    @Test
    void execute_whenPointOutsideDataScope_shouldRejectAtStepFour() throws Exception {
        point = point(Map.of("level", "L1"), true, HIDDEN_SPACE_ID);
        signIn(LIMITED_USER_ID, ControlPermissionCodes.COMMAND_EXECUTE);

        executeExpecting(Map.of("pointId", "9001", "value", 22.5), 403, "CTL-004");
    }

    @Test
    void execute_whenEquipmentUnderMaintenanceLock_shouldRejectAtStepFive() throws Exception {
        jdbcTemplate.update("INSERT INTO control_maintenance_lock "
                        + "(id, project_id, equip_id, locked_by, reason, locked_at, expected_unlock_at) "
                        + "VALUES (1, ?, ?, ?, '检修', ?, ?)",
                PROJECT_ID, EQUIP_ID, USER_ID, OffsetDateTime.now(ZoneOffset.UTC),
                OffsetDateTime.now(ZoneOffset.UTC).plusHours(2));

        executeExpecting(Map.of("pointId", "9001", "value", 22.5), 422, "CTL-005");
    }

    @Test
    void execute_whenValueOutOfRange_shouldRejectAtStepSix() throws Exception {
        executeExpecting(Map.of("pointId", "9001", "value", 35), 422, "CTL-006");
    }

    @Test
    void execute_whenGatewayOffline_shouldRejectAndNotReplayAfterRecovery() throws Exception {
        when(gatewayStatusLookup.isOnline(GATEWAY_ID)).thenReturn(false);
        executeExpecting(Map.of("pointId", "9001", "value", 22.5), 422, "CTL-007");
        verify(mqttPublisher, never()).publish(anyString(), anyString());

        when(gatewayStatusLookup.isOnline(GATEWAY_ID)).thenReturn(true);
        executeExpecting(Map.of("pointId", "9001", "value", 22.5, "confirmToken", "token-1"), 201, null);
        verify(mqttPublisher).publish(eq("P1/GW1/cmd"), anyString());
    }

    @Test
    void execute_whenInterlockReferenceQualityBad_shouldRejectAtStepEight() throws Exception {
        point = point(Map.of(
                "level", "L1",
                "interlocks", List.of(Map.of("expr", "${100050} == 1", "message", "冷冻水泵未运行，禁止开启冷机"))));
        when(currentValueLookup.read(any())).thenReturn(Map.of(
                INTERLOCK_POINT_ID, new CurrentValue(INTERLOCK_POINT_ID, 1D, 4, Instant.now().toEpochMilli())));

        executeExpecting(Map.of("pointId", "9001", "value", 1), 422, "CTL-008");
    }

    @Test
    void execute_whenRateLimited_shouldReturn429() throws Exception {
        when(rateLimiter.acquire(anyLong(), anyLong(), anyLong(), anyInt(), any(RateLimits.class)))
                .thenReturn(RateLimitDecision.deny("每个用户每分钟最多 30 条控制指令"));

        executeExpecting(Map.of("pointId", "9001", "value", 22.5), 429, "CTL-009");
    }

    @Test
    void execute_whenPointBusy_shouldReturn409() throws Exception {
        point = point(Map.of("level", "L1"));
        when(commandLock.tryLock(anyLong(), anyLong(), anyLong(), any())).thenReturn(false);

        executeExpecting(Map.of("pointId", "9001", "value", 22.5), 409, "CTL-010");
    }

    @Test
    void execute_whenConfirmTokenMissing_shouldRejectAtStepEleven() throws Exception {
        executeExpecting(Map.of("pointId", "9001", "value", 22.5), 422, "CTL-011");
    }

    @Test
    void execute_whenConfirmTokenExpiredOrUsed_shouldReject() throws Exception {
        when(confirmTokenStore.consume("token-1")).thenReturn(Optional.empty());

        executeExpecting(Map.of("pointId", "9001", "value", 22.5, "confirmToken", "token-1"), 422, "CTL-011");
    }

    @Test
    void execute_whenConfirmTokenValueMismatch_shouldReject() throws Exception {
        when(confirmTokenStore.consume("token-1")).thenReturn(Optional.of(token(22.0D)));

        executeExpecting(Map.of("pointId", "9001", "value", 22.5, "confirmToken", "token-1"), 422, "CTL-011");
    }

    @Test
    void execute_whenL3WithoutReason_shouldReject() throws Exception {
        point = point(Map.of("level", "L3"));

        mockMvc.perform(post("/api/v1/control/commands")
                        .header(IdempotencyKeyFilter.HEADER, "idem-key-0001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("pointId", "9001", "value", 22.5, "confirmToken", "token-1"))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CTL-011"))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("原因")));
    }

    @Test
    void execute_whenValid_shouldPersistSentCommandAndPublishEnvelope() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/control/commands")
                        .header(IdempotencyKeyFilter.HEADER, "idem-key-0001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("pointId", "9001", "value", 22.5, "confirmToken", "token-1"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("SENT"))
                .andExpect(jsonPath("$.source").value("UI"))
                .andExpect(jsonPath("$.requestedBy").value("1001"))
                .andReturn();

        String commandId = objectMapper.readTree(result.getResponse().getContentAsString()).path("id").asText();
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT status, sent_at, CAST(target_value AS VARCHAR) AS target FROM control_command WHERE id = ?",
                Long.parseLong(commandId));
        assertThat(row.get("status")).isEqualTo("SENT");
        assertThat(row.get("sent_at")).isNotNull();
        assertThat(row.get("target")).isEqualTo("22.5");

        ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
        verify(mqttPublisher).publish(eq("P1/GW1/cmd"), payload.capture());
        JsonNode envelope = objectMapper.readTree(payload.getValue());
        assertThat(envelope.path("v").asInt()).isEqualTo(1);
        assertThat(envelope.path("mid").asText()).hasSize(26);
        assertThat(envelope.path("type").asText()).isEqualTo("cmd");
        assertThat(envelope.path("body").path("cmdId").asLong()).isEqualTo(Long.parseLong(commandId));
        assertThat(envelope.path("body").path("pointId").asLong()).isEqualTo(POINT_ID);
        assertThat(envelope.path("body").path("action").asText()).isEqualTo("WRITE");
        assertThat(envelope.path("body").path("value").asDouble()).isEqualTo(22.5D);
        assertThat(envelope.path("body").path("priority").asInt()).isEqualTo(8);
        assertThat(envelope.path("body").path("readback").path("timeoutMs").asLong()).isEqualTo(10_000L);
        verify(statusNotifier).notify(eq(USER_ID), any());
    }

    @Test
    void execute_whenIdempotencyKeyMissing_shouldReturn400() throws Exception {
        mockMvc.perform(post("/api/v1/control/commands")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("pointId", "9001", "value", 22.5))))
                .andExpect(status().isBadRequest());
    }

    // ---------- 回执与超时 ----------

    @Test
    void ack_whenConfirmed_shouldMarkSuccessAndReleaseLockOnce() throws Exception {
        insertCommand(777L, "SENT", OffsetDateTime.now(ZoneOffset.UTC).plusSeconds(60));
        ackService.handle(ack(777L, "CONFIRMED", "OK", 22.4D));

        assertThat(commandStatus(777L)).isEqualTo("SUCCESS");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT readback_value FROM control_command WHERE id = 777", Double.class)).isEqualTo(22.4D);
        verify(commandLock).unlock(PROJECT_ID, POINT_ID, 777L);

        ackService.handle(ack(777L, "FAILED", "READBACK_MISMATCH", 18.0D));
        assertThat(commandStatus(777L)).isEqualTo("SUCCESS");
        verify(commandLock).unlock(PROJECT_ID, POINT_ID, 777L);
    }

    @Test
    void ack_whenReceivedOrWritten_shouldOnlyUpdateProgress() throws Exception {
        insertCommand(778L, "SENT", OffsetDateTime.now(ZoneOffset.UTC).plusSeconds(60));
        ackService.handle(ack(778L, "RECEIVED", "OK", null));
        ackService.handle(ack(778L, "WRITTEN", "OK", null));

        assertThat(commandStatus(778L)).isEqualTo("SENT");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT ack_stage FROM control_command WHERE id = 778", String.class)).isEqualTo("WRITTEN");
        verify(commandLock, never()).unlock(anyLong(), anyLong(), anyLong());
    }

    @Test
    void timeoutScan_whenDeadlinePassed_shouldMarkTimeoutAndReleaseLock() {
        insertCommand(888L, "SENT", OffsetDateTime.now(ZoneOffset.UTC).minusSeconds(5));

        timeoutService.scan();

        assertThat(commandStatus(888L)).isEqualTo("TIMEOUT");
        verify(commandLock).unlock(PROJECT_ID, POINT_ID, 888L);
        verify(statusNotifier).notify(eq(USER_ID), any());
    }

    // ---------- 记录查询与设置 ----------

    @Test
    void listAndGet_shouldReturnProjectScopedCommands() throws Exception {
        insertCommand(901L, "REJECTED", OffsetDateTime.now(ZoneOffset.UTC).plusSeconds(60));

        mockMvc.perform(get("/api/v1/control/commands").param("pointId", "9001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value("901"))
                .andExpect(jsonPath("$.items[0].status").value("REJECTED"));

        mockMvc.perform(get("/api/v1/control/commands/901"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pointId").value("9001"));

        mockMvc.perform(get("/api/v1/control/commands/999999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CTL-014"));
    }

    @Test
    void settings_whenNotConfigured_shouldReturnDefaults() throws Exception {
        mockMvc.perform(get("/api/v1/control/settings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.maxCommandsPerUserPerMinute").value(30))
                .andExpect(jsonPath("$.maxCommandsPerProjectPerSecond").value(20))
                .andExpect(jsonPath("$.defaultBacnetPriorityUi").value(8));
    }

    @Test
    void settings_whenUpdated_shouldPersistAndAudit() throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("enabled", false);
        body.put("maxCommandsPerUserPerMinute", 10);
        body.put("maxCommandsPerProjectPerSecond", 5);
        body.put("defaultBacnetPriorityUi", 9);
        body.put("defaultBacnetPrioritySchedule", 12);
        body.put("defaultBacnetPriorityRule", 14);

        mockMvc.perform(put("/api/v1/control/settings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.maxCommandsPerUserPerMinute").value(10));

        assertThat(jdbcTemplate.queryForObject(
                "SELECT enabled FROM control_settings WHERE project_id = 1", Boolean.class)).isFalse();
        verify(auditTrail).record(eq("ctl:setting:update"), anyString(), any());
    }

    @Test
    void settings_whenNoWritePermission_shouldReturn403() throws Exception {
        signIn(READ_ONLY_USER_ID, ControlPermissionCodes.SETTING_READ);

        mockMvc.perform(put("/api/v1/control/settings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(Map.of("enabled", false))))
                .andExpect(status().isForbidden());
    }

    // ---------- 辅助方法 ----------

    private void executeExpecting(Map<String, Object> request, int expectedStatus, String expectedCode)
            throws Exception {
        var perform = mockMvc.perform(post("/api/v1/control/commands")
                        .header(IdempotencyKeyFilter.HEADER, "idem-key-" + System.nanoTime())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(request)))
                .andExpect(status().is(expectedStatus));
        if (expectedCode != null) {
            perform.andExpect(jsonPath("$.code").value(expectedCode));
        }
    }

    private String body(Map<String, Object> request) throws Exception {
        return objectMapper.writeValueAsString(request);
    }

    private ConfirmTokenPayload token(Object value) {
        try {
            return new ConfirmTokenPayload(PROJECT_ID, USER_ID, POINT_ID, "WRITE",
                    objectMapper.writeValueAsString(value), Instant.now().plusSeconds(30));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private ControlPointRef point(Map<String, Object> policy) {
        return point(policy, true);
    }

    private ControlPointRef point(Map<String, Object> policy, boolean writable) {
        return point(policy, writable, VISIBLE_SPACE_ID);
    }

    private ControlPointRef point(Map<String, Object> policy, boolean writable, Long spaceId) {
        return new ControlPointRef(POINT_ID, PROJECT_ID, "P1", EQUIP_ID, spaceId, writable, true, "ANALOG", "degC",
                GATEWAY_ID, "GW1", true, 3L, 3L, policy);
    }

    private void insertSettings(boolean enabled) {
        jdbcTemplate.update("INSERT INTO control_settings (project_id, enabled, max_commands_per_user_per_minute, "
                        + "max_commands_per_project_per_second, default_bacnet_priority_ui, "
                        + "default_bacnet_priority_schedule, default_bacnet_priority_rule, updated_at) "
                        + "VALUES (?, ?, 30, 20, 8, 12, 14, ?)",
                PROJECT_ID, enabled, OffsetDateTime.now(ZoneOffset.UTC));
    }

    private void insertCommand(long id, String status, OffsetDateTime timeoutAt) {
        jdbcTemplate.update("INSERT INTO control_command (id, project_id, point_id, equip_id, gateway_id, action, "
                        + "source, requested_by, status, sent_at, timeout_at, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, 'WRITE', 'UI', ?, ?, ?, ?, ?, ?)",
                id, PROJECT_ID, POINT_ID, EQUIP_ID, GATEWAY_ID, USER_ID, status,
                OffsetDateTime.now(ZoneOffset.UTC), timeoutAt, OffsetDateTime.now(ZoneOffset.UTC),
                OffsetDateTime.now(ZoneOffset.UTC));
    }

    private String ack(long commandId, String stage, String code, Double readback) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("cmdId", commandId);
        body.put("stage", stage);
        body.put("code", code);
        if (readback != null) {
            body.put("readback", readback);
        }
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("v", 1);
        envelope.put("mid", "01J8Z5B3C7D1E5F9G3H7J1K5M9");
        envelope.put("ts", System.currentTimeMillis());
        envelope.put("type", "cmdAck");
        envelope.put("body", body);
        return objectMapper.writeValueAsString(envelope);
    }

    private String commandStatus(long commandId) {
        return jdbcTemplate.queryForObject("SELECT status FROM control_command WHERE id = ?", String.class,
                commandId);
    }

    private int rejectedCount() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM control_command WHERE status = 'REJECTED'", Integer.class);
        return count == null ? 0 : count;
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

    /** 只加载控制模块与公共基础组件；Redis/MQTT/asset 查询用 Mock 替换。 */
    @SpringBootApplication(scanBasePackages = "com.bms.platform.control")
    @MapperScan("com.bms.platform.control.infra.mapper")
    @EnableMethodSecurity
    @Import({SharedConfig.class, MybatisPlusConfig.class, GlobalExceptionHandler.class,
            IamSecurityExceptionHandler.class, IdempotencyKeyFilter.class, TraceIdFilter.class,
            TenantContextFilter.class})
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
    }
}
