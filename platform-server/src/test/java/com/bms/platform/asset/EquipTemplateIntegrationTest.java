package com.bms.platform.asset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bms.platform.asset.api.AssetErrorCode;
import com.bms.platform.asset.app.EquipTemplateService;
import com.bms.platform.asset.app.EquipmentService;
import com.bms.platform.asset.app.PointService;
import com.bms.platform.asset.app.view.CompletenessView;
import com.bms.platform.asset.app.view.EquipmentView;
import com.bms.platform.asset.app.view.PointView;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.tenant.TenantContext;
import com.bms.platform.shared.web.PageParams;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;

/**
 * T13 验收：按模板创建设备自动生成必需点位（semantic_key 正确），完整性检查报告缺失项。
 */
@SpringBootTest(classes = AssetIntegrationTest.TestApplication.class, properties = {
        "spring.datasource.url=jdbc:h2:mem:bms_asset;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.sql.init.mode=never",
        "spring.flyway.enabled=false"
})
@AutoConfigureMockMvc(addFilters = false)
@Sql(scripts = "/asset-test-schema.sql")
class EquipTemplateIntegrationTest {

    private static final long PROJECT_ID = 1L;

    private static final long USER_ID = 1001L;

    private static final long TEMPLATE_ID = 5001L;

    @Autowired
    private EquipTemplateService equipTemplateService;

    @Autowired
    private EquipmentService equipmentService;

    @Autowired
    private PointService pointService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("INSERT INTO project (id, code, name, timezone, status, created_at, updated_at, version) "
                + "VALUES (1, 'p1', '项目一', 'Asia/Shanghai', 'ACTIVE', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0)");
        jdbcTemplate.update("INSERT INTO space (id, project_id, parent_id, type, code, name, path, depth, version, "
                + "deleted) VALUES (10, 1, NULL, 'SITE', 'S-10', '园区', '/10/', 1, 0, FALSE)");
        TenantContext.set(PROJECT_ID, USER_ID);
        signIn();
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
    }

    @Test
    void listTemplates_shouldReturnBuiltinTemplates() {
        assertThat(equipTemplateService.list(PROJECT_ID, "ahu"))
                .extracting(view -> view.equipType())
                .containsExactly("ahu");
        assertThat(equipTemplateService.list(PROJECT_ID, null)).isNotEmpty();
    }

    @Test
    void createFromTemplate_shouldGenerateSkeletonPointsWithCanonicalSemanticKeys() {
        EquipmentView equipment = equipTemplateService.createFromTemplate(
                PROJECT_ID, TEMPLATE_ID, "AHU-01", "一层空调箱", 10L, null);

        assertThat(equipment.templateId()).isEqualTo(TEMPLATE_ID);
        assertThat(equipment.markers()).contains("ahu");

        List<PointView> points = pointService.list(PROJECT_ID, PageParams.of(1, 20, null),
                null, null, "ahu", null, null, null, null).items();
        assertThat(points).hasSize(3);
        assertThat(points).extracting(PointView::semanticKey)
                .containsExactlyInAnyOrder("supply-air-temp-sensor", "supply-air-run-sensor", "supply-air-temp-sp");
        assertThat(points).allMatch(point -> point.equipId().equals(equipment.id()));
        assertThat(points).filteredOn(point -> "supply-air-temp-sp".equals(point.semanticKey()))
                .allMatch(PointView::writable);

        CompletenessView completeness = equipTemplateService.completeness(PROJECT_ID, equipment.id());
        assertThat(completeness.complete()).isTrue();
        assertThat(completeness.missing()).isEmpty();
    }

    @Test
    void completeness_whenRequiredPointDeleted_shouldReportMissing() {
        EquipmentView equipment = equipTemplateService.createFromTemplate(
                PROJECT_ID, TEMPLATE_ID, "AHU-02", "二层空调箱", 10L, null);
        Long pointId = jdbcTemplate.queryForObject(
                "SELECT id FROM point WHERE equip_id = ? AND semantic_key = 'supply-air-run-sensor'",
                Long.class, equipment.id());

        pointService.delete(PROJECT_ID, pointId);

        CompletenessView completeness = equipTemplateService.completeness(PROJECT_ID, equipment.id());
        assertThat(completeness.complete()).isFalse();
        assertThat(completeness.missing())
                .extracting(CompletenessView.MissingPointView::semanticKey)
                .containsExactly("supply-air-run-sensor");
    }

    @Test
    void createFromTemplate_whenTemplateNotFound_shouldReject() {
        assertThatThrownBy(() -> equipTemplateService.createFromTemplate(
                PROJECT_ID, 999999L, "AHU-X", "不存在模板", 10L, null))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(AssetErrorCode.TEMPLATE_NOT_FOUND));
    }

    @Test
    void createFromTemplate_viaApi_shouldReturnEquipmentWithTemplate() throws Exception {
        mockMvc.perform(post("/api/v1/equipments:from-template")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "templateId", String.valueOf(TEMPLATE_ID),
                                "code", "AHU-API",
                                "name", "接口空调箱",
                                "spaceId", "10"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isString())
                .andExpect(jsonPath("$.templateId").value(String.valueOf(TEMPLATE_ID)));

        mockMvc.perform(get("/api/v1/equip-templates").param("equipType", "ahu"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.equipType == 'ahu')]").isNotEmpty());
    }

    private void signIn() {
        Instant now = Instant.now();
        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "HS256")
                .subject(Long.toString(USER_ID))
                .issuedAt(now)
                .expiresAt(now.plusSeconds(600))
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt, List.of(), "test"));
    }
}
