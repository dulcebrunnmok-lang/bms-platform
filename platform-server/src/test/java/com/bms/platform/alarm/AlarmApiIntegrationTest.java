package com.bms.platform.alarm;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bms.platform.alarm.api.AlarmPermissionCodes;
import com.bms.platform.alarm.app.AlarmEventService;
import com.bms.platform.alarm.app.RaiseAlarmCommand;
import com.bms.platform.asset.api.AlarmPointLookup;
import com.bms.platform.asset.api.AlarmPointRef;
import com.bms.platform.asset.api.GatewayRefLookup;
import com.bms.platform.asset.api.SpaceSubtreeLookup;
import com.bms.platform.asset.api.SpaceVisibilityLookup;
import com.bms.platform.iam.api.AuditTrail;
import com.bms.platform.iam.api.DataScopeService;
import com.bms.platform.iam.api.ProjectMemberLookup;
import com.bms.platform.iam.web.IamSecurityExceptionHandler;
import com.bms.platform.realtime.api.CurrentValueLookup;
import com.bms.platform.shared.config.SharedConfig;
import com.bms.platform.shared.error.GlobalExceptionHandler;
import com.bms.platform.shared.mybatis.MybatisPlusConfig;
import com.bms.platform.shared.tenant.TenantContext;
import com.bms.platform.shared.web.IdempotencyKeyFilter;
import com.bms.platform.shared.web.TenantContextFilter;
import com.bms.platform.shared.web.TraceIdFilter;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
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
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;

/**
 * T33 验收（H2 + MockMvc）：规则 CRUD、语义选择器预览、活动/历史告警、确认与屏蔽。
 */
@SpringBootTest(classes = AlarmApiIntegrationTest.TestApplication.class, properties = {
        "spring.datasource.url=jdbc:h2:mem:bms_alarm;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.sql.init.mode=never",
        "spring.flyway.enabled=false",
        "bms.alarm.enabled=false",
        "bms.alarm.consumer-enabled=false"
})
@AutoConfigureMockMvc(addFilters = false)
@Sql(scripts = "/alarm-test-schema.sql")
class AlarmApiIntegrationTest {

    private static final long PROJECT_ID = 1L;

    private static final long USER_ID = 1001L;

    private static final long LIMITED_USER_ID = 1002L;

    private static final long POINT_ID = 9001L;

    private static final long POINT_ID_2 = 9002L;

    private static final long VISIBLE_SPACE_ID = 10L;

    private static final long HIDDEN_SPACE_ID = 20L;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AlarmEventService eventService;

    @MockBean
    private AlarmPointLookup pointLookup;

    @MockBean
    private GatewayRefLookup gatewayRefLookup;

    @MockBean
    private CurrentValueLookup currentValueLookup;

    @MockBean
    private SpaceVisibilityLookup spaceVisibilityLookup;

    @MockBean
    private SpaceSubtreeLookup spaceSubtreeLookup;

    @MockBean
    private AuditTrail auditTrail;

    @MockBean
    private ProjectMemberLookup projectMemberLookup;

    private AlarmPointRef point;

    @BeforeEach
    void setUp() {
        TenantContext.set(PROJECT_ID, USER_ID);
        signIn(USER_ID, AlarmPermissionCodes.RULE_READ, AlarmPermissionCodes.RULE_WRITE,
                AlarmPermissionCodes.ALARM_READ, AlarmPermissionCodes.ALARM_HANDLE,
                AlarmPermissionCodes.SHELF_READ, AlarmPermissionCodes.SHELF_WRITE,
                AlarmPermissionCodes.NOTIFY_READ, AlarmPermissionCodes.NOTIFY_WRITE);
        point = new AlarmPointRef(POINT_ID, PROJECT_ID, 700L, VISIBLE_SPACE_ID, 501L, "SAT-1", "送风温度",
                "supply-air-temp-sensor", "DOUBLE", List.of("sensor"));
        when(pointLookup.find(PROJECT_ID, POINT_ID)).thenReturn(Optional.of(point));
        when(pointLookup.find(PROJECT_ID, POINT_ID_2)).thenReturn(Optional.empty());
        when(pointLookup.match(eq(PROJECT_ID), any())).thenReturn(List.of(point,
                new AlarmPointRef(POINT_ID_2, PROJECT_ID, 701L, HIDDEN_SPACE_ID, 501L, "SAT-2", "送风温度2",
                        "supply-air-temp-sensor", "DOUBLE", List.of("sensor"))));
        when(spaceVisibilityLookup.visibleSpaceIds(PROJECT_ID)).thenReturn(List.of(VISIBLE_SPACE_ID));
        when(spaceSubtreeLookup.subtreeIds(PROJECT_ID, VISIBLE_SPACE_ID)).thenReturn(List.of(VISIBLE_SPACE_ID));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
    }

    @Test
    void pointRule_shouldCreatePreviewAndList() throws Exception {
        String body = mockMvc.perform(post("/api/v1/alarm-rules")
                        .header("X-Project-Id", Long.toString(PROJECT_ID))
                        .header(IdempotencyKeyFilter.HEADER, "alarm-rule-create-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"送风温度过高","scopeKind":"POINT","pointId":"9001",
                                 "ruleType":"HIGH","params":{"high":30,"deadband":1,"durationS":0},
                                 "level":2,"enabled":true}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.matchedPointCount").value(1))
                .andReturn().getResponse().getContentAsString();
        String ruleId = com.jayway.jsonpath.JsonPath.read(body, "$.id");

        mockMvc.perform(get("/api/v1/alarm-rules")
                        .header("X-Project-Id", Long.toString(PROJECT_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].ruleType").value("HIGH"));

        mockMvc.perform(post("/api/v1/alarm-rules/" + ruleId + ":preview")
                        .header("X-Project-Id", Long.toString(PROJECT_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.matchedCount").value(1))
                .andExpect(jsonPath("$.points[0].code").value("SAT-1"));
    }

    @Test
    void selectorRule_shouldMatchAllPointsInPreview() throws Exception {
        String body = mockMvc.perform(post("/api/v1/alarm-rules")
                        .header("X-Project-Id", Long.toString(PROJECT_ID))
                        .header(IdempotencyKeyFilter.HEADER, "alarm-rule-create-2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"所有送风温度","scopeKind":"SELECTOR",
                                 "selector":{"semanticKeys":["supply-air-temp-sensor"]},
                                 "ruleType":"HIGH","params":{"high":30},"level":3,"enabled":true}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.matchedPointCount").value(2))
                .andReturn().getResponse().getContentAsString();
        String ruleId = com.jayway.jsonpath.JsonPath.read(body, "$.id");

        mockMvc.perform(post("/api/v1/alarm-rules/" + ruleId + ":preview")
                        .header("X-Project-Id", Long.toString(PROJECT_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.matchedCount").value(2))
                .andExpect(jsonPath("$.points[1].semanticKey").value("supply-air-temp-sensor"));
    }

    @Test
    void invalidParams_shouldReturn422() throws Exception {
        mockMvc.perform(post("/api/v1/alarm-rules")
                        .header("X-Project-Id", Long.toString(PROJECT_ID))
                        .header(IdempotencyKeyFilter.HEADER, "alarm-rule-create-3")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"缺阈值","scopeKind":"POINT","pointId":"9001",
                                 "ruleType":"HIGH","params":{},"level":2,"enabled":true}
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("ALM-003"));
    }

    @Test
    void activeAlarms_shouldRespectDataScopeAndSupportAckAndClose() throws Exception {
        var visible = eventService.raise(new RaiseAlarmCommand(PROJECT_ID, 1L, POINT_ID, 700L,
                VISIBLE_SPACE_ID, 501L, 2, "规则", "送风温度", 31d, "RULE", null, null));
        var hidden = eventService.raise(new RaiseAlarmCommand(PROJECT_ID, 1L, POINT_ID_2, 701L,
                HIDDEN_SPACE_ID, 501L, 3, "规则", "送风温度2", 32d, "RULE", null, null));

        // 受限用户只能看到可见空间内的告警
        signIn(LIMITED_USER_ID, AlarmPermissionCodes.ALARM_READ, AlarmPermissionCodes.ALARM_HANDLE);
        mockMvc.perform(get("/api/v1/alarms/active")
                        .header("X-Project-Id", Long.toString(PROJECT_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].pointId").value(Long.toString(POINT_ID)));

        // 全项目用户批量确认
        signIn(USER_ID, AlarmPermissionCodes.ALARM_READ, AlarmPermissionCodes.ALARM_HANDLE);
        mockMvc.perform(post("/api/v1/alarms/batch-ack")
                        .header("X-Project-Id", Long.toString(PROJECT_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\":[\"" + visible.id() + "\",\"" + hidden.id() + "\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.succeeded").value(2))
                .andExpect(jsonPath("$.failed").value(0));

        mockMvc.perform(post("/api/v1/alarms/" + visible.id() + ":close")
                        .header("X-Project-Id", Long.toString(PROJECT_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"现场已处理\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));
    }

    @Test
    void notifyPolicy_shouldCreateUpdateListAndDelete() throws Exception {
        String body = mockMvc.perform(post("/api/v1/notify-policies")
                        .header("X-Project-Id", Long.toString(PROJECT_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"值班通知","channels":[{"kind":"IN_APP"},
                                 {"kind":"SMS","targets":["13800000000"]}],"escalateAfterMinutes":10}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.channels.length()").value(2))
                .andReturn().getResponse().getContentAsString();
        String policyId = com.jayway.jsonpath.JsonPath.read(body, "$.id");

        mockMvc.perform(put("/api/v1/notify-policies/" + policyId)
                        .header("X-Project-Id", Long.toString(PROJECT_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"值班通知-升级","channels":[{"kind":"IN_APP"}],
                                 "escalateAfterMinutes":5,"enabled":true}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.escalateAfterMinutes").value(5));

        mockMvc.perform(get("/api/v1/notify-policies")
                        .header("X-Project-Id", Long.toString(PROJECT_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        mockMvc.perform(delete("/api/v1/notify-policies/" + policyId)
                        .header("X-Project-Id", Long.toString(PROJECT_ID)))
                .andExpect(status().isNoContent());
    }

    @Test
    void shelf_shouldCreateListAndDelete() throws Exception {        String body = mockMvc.perform(post("/api/v1/alarm-shelves")
                        .header("X-Project-Id", Long.toString(PROJECT_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"pointIds":["9001"],"reason":"计划检修",
                                 "beginsAt":"2026-12-24T00:00:00Z","endsAt":"2026-12-25T00:00:00Z"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.pointIds[0]").value("9001"))
                .andReturn().getResponse().getContentAsString();
        String shelfId = com.jayway.jsonpath.JsonPath.read(body, "$.id");

        mockMvc.perform(get("/api/v1/alarm-shelves")
                        .header("X-Project-Id", Long.toString(PROJECT_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        mockMvc.perform(delete("/api/v1/alarm-shelves/" + shelfId)
                        .header("X-Project-Id", Long.toString(PROJECT_ID)))
                .andExpect(status().isNoContent());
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

    /** 只加载告警模块与公共基础组件；asset/realtime 查询用 Mock 替换。 */
    @SpringBootApplication(scanBasePackages = "com.bms.platform.alarm")
    @MapperScan("com.bms.platform.alarm.infra.mapper")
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
