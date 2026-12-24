package com.bms.platform.shared.tenant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bms.platform.shared.tenant.fixture.DemoItem;
import com.bms.platform.shared.tenant.fixture.DemoItemService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.actuate.autoconfigure.security.servlet.ManagementWebSecurityAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 多租户隔离验收测试（T04）：跨项目访问返回 404，且写入/查询自动附加 project_id。
 */
@SpringBootTest(classes = TenantIsolationTest.TestApplication.class, properties = {
        "spring.datasource.url=jdbc:h2:mem:bms_tenant;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.sql.init.mode=never",
        "spring.flyway.enabled=false"
})
@AutoConfigureMockMvc
class TenantIsolationTest {

    private static final String PROJECT_HEADER = "X-Project-Id";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DemoItemService service;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("DROP TABLE IF EXISTS demo_item");
        jdbcTemplate.execute(
                "CREATE TABLE demo_item (id BIGINT PRIMARY KEY, project_id BIGINT NOT NULL, name VARCHAR(64))");

        try (TenantContext.Scope ignored = TenantContext.useProject(1L)) {
            service.create(new DemoItem(1001L, "项目一设备"));
        }
        try (TenantContext.Scope ignored = TenantContext.useProject(2L)) {
            service.create(new DemoItem(2001L, "项目二设备"));
        }
    }

    @Test
    void create_whenTenantPresent_shouldFillProjectIdAutomatically() {
        Long projectOfItem1001 = jdbcTemplate.queryForObject(
                "SELECT project_id FROM demo_item WHERE id = 1001", Long.class);
        Long projectOfItem2001 = jdbcTemplate.queryForObject(
                "SELECT project_id FROM demo_item WHERE id = 2001", Long.class);

        assertThat(projectOfItem1001).isEqualTo(1L);
        assertThat(projectOfItem2001).isEqualTo(2L);
    }

    @Test
    void get_whenRowBelongsToOtherProject_shouldReturn404() throws Exception {
        mockMvc.perform(get("/demo-items/2001").header(PROJECT_HEADER, "1"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("SYS-404"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test
    void get_whenRowBelongsToCurrentProject_shouldReturn200() throws Exception {
        mockMvc.perform(get("/demo-items/1001").header(PROJECT_HEADER, "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("项目一设备"));
    }

    @Test
    void list_shouldOnlyReturnCurrentProjectRows() throws Exception {
        mockMvc.perform(get("/demo-items").header(PROJECT_HEADER, "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(2001));
    }

    @Test
    void getAcrossProjects_whenTenantIgnored_shouldSeeOtherProjectRow() {
        try (TenantContext.Scope ignored = TenantContext.useProject(1L)) {
            DemoItem item = service.getAcrossProjects(2001L);

            assertThat(item).isNotNull();
            assertThat(item.getName()).isEqualTo("项目二设备");
        }
    }

    /**
     * 只验证多租户过滤：排除 Spring Security 自动配置（T10 引入），否则匿名请求会被统一 401。
     */
    @SpringBootApplication(scanBasePackages = "com.bms.platform.shared",
            exclude = {SecurityAutoConfiguration.class, ManagementWebSecurityAutoConfiguration.class})
    @MapperScan({"com.bms.platform.shared.tenant.fixture", "com.bms.platform.shared.asynctask"})
    static class TestApplication {
    }
}
