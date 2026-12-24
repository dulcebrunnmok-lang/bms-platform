package com.bms.platform.iam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bms.platform.iam.api.DataScopeService;
import com.bms.platform.iam.api.SpacePathLookup;
import com.bms.platform.iam.infra.mapper.AuditLogMapper;
import com.bms.platform.shared.config.SharedConfig;
import com.bms.platform.shared.error.GlobalExceptionHandler;
import com.bms.platform.shared.mybatis.MybatisPlusConfig;
import com.bms.platform.shared.web.IdempotencyKeyFilter;
import com.bms.platform.shared.web.TenantContextFilter;
import com.bms.platform.shared.web.TraceIdFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * T10 验收测试（H2 + 完整安全过滤器链）：
 * <ul>
 *   <li>连续失败 5 次锁定账号；</li>
 *   <li>Refresh Token 重复使用会吊销全部会话；</li>
 *   <li>无项目/空间数据权限被拒绝，空间子树过滤正确；</li>
 *   <li>审计日志只增不改，写操作自动落审计。</li>
 * </ul>
 */
@SpringBootTest(classes = IamIntegrationTest.TestApplication.class, properties = {
        "spring.datasource.url=jdbc:h2:mem:bms_iam;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.sql.init.mode=never",
        "spring.flyway.enabled=false",
        "bms.iam.jwt.secret=integration-test-secret-key-0123456789"
})
@AutoConfigureMockMvc
@Sql(scripts = "/iam-test-schema.sql")
class IamIntegrationTest {

    private static final long PROJECT_ID = 1L;

    private static final String PASSWORD = "Str0ng-Passw0rd";

    private static final String WRONG_PASSWORD = "Wrong-Passw0rd1";

    private static final String PROJECT_HEADER = "X-Project-Id";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private DataScopeService dataScopeService;

    @Autowired
    private ObjectMapper objectMapper;

    private String adminToken;

    @BeforeEach
    void setUp() throws Exception {
        String hash = passwordEncoder.encode(PASSWORD);
        insertUser(1001L, "admin", hash);
        insertUser(1002L, "other-project", hash);
        insertUser(1003L, "no-permission", hash);
        insertUser(1004L, "space-limited", hash);

        insertRole(2001L, PROJECT_ID, "admin");
        grant(2001L, "iam:user:read", "iam:user:write", "iam:role:read", "iam:role:write", "iam:audit:read");
        assign(1001L, 2001L);
        insertScope(3001L, PROJECT_ID, 2001L, null);

        insertRole(2002L, 2L, "other-admin");
        grant(2002L, "iam:user:read");
        assign(1002L, 2002L);

        insertRole(2003L, PROJECT_ID, "empty-role");
        assign(1003L, 2003L);

        insertRole(2004L, PROJECT_ID, "space-limited");
        grant(2004L, "iam:user:read");
        assign(1004L, 2004L);
        insertScope(3004L, PROJECT_ID, 2004L, 10L);

        adminToken = login("admin", PASSWORD);
    }

    @Test
    void getUsers_whenNotAuthenticated_shouldReturn401ProblemDetails() throws Exception {
        mockMvc.perform(get("/api/v1/users").header(PROJECT_HEADER, PROJECT_ID))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("SYS-401"));
    }

    @Test
    void login_whenPasswordWrong_shouldReturn401AndWriteAuditLog() throws Exception {
        mockMvc.perform(loginRequest("admin", WRONG_PASSWORD))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("IAM-001"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());

        Integer failures = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM iam_audit_log WHERE action = 'auth:login-failed'", Integer.class);
        assertThat(failures).isEqualTo(1);
    }

    @Test
    void login_whenFiveConsecutiveFailures_shouldLockAccount() throws Exception {
        for (int i = 0; i < 4; i++) {
            mockMvc.perform(loginRequest("admin", WRONG_PASSWORD)).andExpect(status().isUnauthorized());
        }
        mockMvc.perform(loginRequest("admin", WRONG_PASSWORD))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("IAM-003"));

        mockMvc.perform(loginRequest("admin", PASSWORD))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("IAM-003"));
    }

    @Test
    void login_shouldReturnHttpOnlySecureStrictCookie() throws Exception {
        MvcResult result = mockMvc.perform(loginRequest("admin", PASSWORD))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.expiresIn").value(1800))
                .andReturn();

        String setCookie = result.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertThat(setCookie)
                .contains("refresh_token=")
                .contains("HttpOnly")
                .contains("Secure")
                .contains("SameSite=Strict");
    }

    @Test
    void refresh_whenTokenReused_shouldRevokeAllSessions() throws Exception {
        MvcResult login = mockMvc.perform(loginRequest("admin", PASSWORD)).andExpect(status().isOk()).andReturn();
        String firstToken = refreshTokenOf(login);

        MvcResult refreshed = mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(new Cookie("refresh_token", firstToken)))
                .andExpect(status().isOk())
                .andReturn();
        String secondToken = refreshTokenOf(refreshed);
        assertThat(secondToken).isNotEqualTo(firstToken);

        // 旧 Token 再次使用：识别为重放，吊销全部会话
        mockMvc.perform(post("/api/v1/auth/refresh").cookie(new Cookie("refresh_token", firstToken)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("IAM-002"));

        // 新 Token 也因此失效
        mockMvc.perform(post("/api/v1/auth/refresh").cookie(new Cookie("refresh_token", secondToken)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void logout_shouldRevokeCurrentSession() throws Exception {
        MvcResult login = mockMvc.perform(loginRequest("admin", PASSWORD)).andReturn();
        String refreshToken = refreshTokenOf(login);

        mockMvc.perform(post("/api/v1/auth/logout")
                        .header("Authorization", bearer(adminToken))
                        .cookie(new Cookie("refresh_token", refreshToken)))
                .andExpect(status().isNoContent())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, org.hamcrest.Matchers.containsString("Max-Age=0")));

        mockMvc.perform(post("/api/v1/auth/refresh").cookie(new Cookie("refresh_token", refreshToken)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void getMe_shouldReturnPermissionsAndAccessibleProjects() throws Exception {
        mockMvc.perform(get("/api/v1/me").header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("admin"))
                .andExpect(jsonPath("$.permissions", hasItem("iam:user:read")))
                .andExpect(jsonPath("$.projects[0].id").value("1"));
    }

    @Test
    void listUsers_whenLackingPermission_shouldReturn403() throws Exception {
        String token = login("no-permission", PASSWORD);

        mockMvc.perform(get("/api/v1/users")
                        .header("Authorization", bearer(token))
                        .header(PROJECT_HEADER, PROJECT_ID))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SYS-403"));
    }

    @Test
    void listUsers_whenProjectNotAccessible_shouldReturn403() throws Exception {
        String token = login("other-project", PASSWORD);

        mockMvc.perform(get("/api/v1/users")
                        .header("Authorization", bearer(token))
                        .header(PROJECT_HEADER, PROJECT_ID))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("IAM-012"));
    }

    @Test
    void listUsers_whenAuthorized_shouldReturnPage() throws Exception {
        mockMvc.perform(get("/api/v1/users")
                        .header("Authorization", bearer(adminToken))
                        .header(PROJECT_HEADER, PROJECT_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(4))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.items[0].id").isNotEmpty());
    }

    @Test
    void createUser_whenWeakPassword_shouldReturn422() throws Exception {
        mockMvc.perform(post("/api/v1/users")
                        .header("Authorization", bearer(adminToken))
                        .header(PROJECT_HEADER, PROJECT_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "weak-user",
                                "password", "1234567890"))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("IAM-009"));
    }

    @Test
    void createUser_whenRoleFromAnotherProject_shouldReturn422() throws Exception {
        mockMvc.perform(post("/api/v1/users")
                        .header("Authorization", bearer(adminToken))
                        .header(PROJECT_HEADER, PROJECT_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "cross-project-user",
                                "password", PASSWORD,
                                "roleIds", List.of("2002")))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("IAM-015"));
    }

    @Test
    void createUser_shouldWriteAuditLogWithActor() throws Exception {
        mockMvc.perform(post("/api/v1/users")
                        .header("Authorization", bearer(adminToken))
                        .header(PROJECT_HEADER, PROJECT_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "created-user",
                                "password", PASSWORD,
                                "roleIds", List.of("2001")))))
                .andExpect(status().isCreated());

        Map<String, Object> audit = jdbcTemplate.queryForMap(
                "SELECT actor_id, project_id, action FROM iam_audit_log WHERE action = 'iam:user:create'");
        assertThat(((Number) audit.get("actor_id")).longValue()).isEqualTo(1001L);
        assertThat(((Number) audit.get("project_id")).longValue()).isEqualTo(PROJECT_ID);
    }

    @Test
    void isSpaceVisible_whenRoleLimitedToSubtree_shouldFilterSiblings() {
        // 角色数据权限限定在空间 10，10 的子树（11、12）可见，其他空间不可见
        assertThat(dataScopeService.isSpaceVisible(1004L, PROJECT_ID, 10L)).isTrue();
        assertThat(dataScopeService.isSpaceVisible(1004L, PROJECT_ID, 11L)).isTrue();
        assertThat(dataScopeService.isSpaceVisible(1004L, PROJECT_ID, 12L)).isTrue();
        assertThat(dataScopeService.isSpaceVisible(1004L, PROJECT_ID, 20L)).isFalse();

        // 未限定空间的角色拥有整个项目的数据权限
        assertThat(dataScopeService.canAccessWholeProject(1001L, PROJECT_ID)).isTrue();
        assertThat(dataScopeService.isSpaceVisible(1001L, PROJECT_ID, 999L)).isTrue();

        // 跨项目不可见
        assertThat(dataScopeService.canAccessProject(1004L, 2L)).isFalse();
        assertThat(dataScopeService.visibleSpaceRoots(1004L, PROJECT_ID)).containsExactly(10L);
    }

    @Test
    void auditLogMapper_shouldExposeOnlyAppendAndQuery() {
        List<String> writeMethods = List.of(AuditLogMapper.class.getDeclaredMethods()).stream()
                .map(Method::getName)
                .filter(name -> name.startsWith("update") || name.startsWith("delete") || name.startsWith("remove"))
                .toList();

        assertThat(writeMethods).isEmpty();
    }

    @Test
    void deleteUser_shouldSoftDeleteAndAppendAudit() throws Exception {
        mockMvc.perform(delete("/api/v1/users/1003")
                        .header("Authorization", bearer(adminToken))
                        .header(PROJECT_HEADER, PROJECT_ID))
                .andExpect(status().isNoContent());

        Boolean deleted = jdbcTemplate.queryForObject("SELECT deleted FROM iam_user WHERE id = 1003", Boolean.class);
        assertThat(deleted).isTrue();
        Integer audits = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM iam_audit_log WHERE action = 'iam:user:delete'", Integer.class);
        assertThat(audits).isEqualTo(1);
    }

    private void insertUser(long id, String username, String passwordHash) {
        jdbcTemplate.update("INSERT INTO iam_user (id, username, password_hash, enabled, failed_login_count, "
                        + "created_at, updated_at, version, deleted) "
                        + "VALUES (?, ?, ?, TRUE, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, FALSE)",
                id, username, passwordHash);
    }

    private void insertRole(long id, long projectId, String code) {
        jdbcTemplate.update("INSERT INTO iam_role (id, project_id, code, name, created_at, updated_at, version, deleted) "
                        + "VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, FALSE)",
                id, projectId, code, code);
    }

    private void grant(long roleId, String... codes) {
        for (String code : codes) {
            jdbcTemplate.update("INSERT INTO iam_role_permission (role_id, permission_code) VALUES (?, ?)",
                    roleId, code);
        }
    }

    private void assign(long userId, long roleId) {
        jdbcTemplate.update("INSERT INTO iam_user_role (user_id, role_id) VALUES (?, ?)", userId, roleId);
    }

    private void insertScope(long id, long projectId, long roleId, Long spaceId) {
        if (spaceId == null) {
            jdbcTemplate.update("INSERT INTO iam_role_data_scope (id, project_id, role_id, created_at) "
                    + "VALUES (?, ?, ?, CURRENT_TIMESTAMP)", id, projectId, roleId);
        } else {
            jdbcTemplate.update("INSERT INTO iam_role_data_scope (id, project_id, role_id, space_id, created_at) "
                    + "VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP)", id, projectId, roleId, spaceId);
        }
    }

    private MockHttpServletRequestBuilder loginRequest(String username, String password) throws Exception {
        return post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("username", username, "password", password)));
    }

    private String login(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(loginRequest(username, password))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private static String refreshTokenOf(MvcResult result) {
        String setCookie = result.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertThat(setCookie).isNotNull();
        return setCookie.split(";", 2)[0].split("=", 2)[1];
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    /**
     * 只加载 IAM 与公共基础组件；提供一个测试用的空间路径实现（M02 落地前的替身）。
     *
     * <p>不扫描整个 shared 包：其中有多租户测试夹具（DemoItemController 等），
     * 它们的 Mapper 由 {@code TenantIsolationTest} 自行注册。
     */
    @SpringBootApplication(scanBasePackages = "com.bms.platform.iam")
    @Import({SharedConfig.class, MybatisPlusConfig.class, GlobalExceptionHandler.class,
            TraceIdFilter.class, TenantContextFilter.class, IdempotencyKeyFilter.class})
    static class TestApplication {

        @Bean
        SpacePathLookup spacePathLookup() {
            Map<Long, String> paths = Map.of(
                    10L, "/10/",
                    11L, "/10/11/",
                    12L, "/10/12/",
                    20L, "/20/");
            return (projectId, spaceId) -> projectId == PROJECT_ID
                    ? Optional.ofNullable(paths.get(spaceId))
                    : Optional.empty();
        }
    }
}
