package com.bms.platform.graphic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bms.platform.asset.infra.AssetEquipPointLookup;
import com.bms.platform.asset.infra.AssetPointLookup;
import com.bms.platform.graphic.api.GraphicPermissionCodes;
import com.bms.platform.graphic.app.BuiltinGraphicCatalog;
import com.bms.platform.graphic.app.GraphicAccessGuard;
import com.bms.platform.graphic.app.GraphicRuntimeService;
import com.bms.platform.graphic.app.GraphicService;
import com.bms.platform.graphic.app.StoredFileService;
import com.bms.platform.graphic.app.SymbolService;
import com.bms.platform.graphic.infra.GraphicProperties;
import com.bms.platform.graphic.web.FileController;
import com.bms.platform.graphic.web.GraphicController;
import com.bms.platform.graphic.web.SymbolController;
import com.bms.platform.iam.api.AuditTrail;
import com.bms.platform.iam.api.DataScopeService;
import com.bms.platform.iam.web.IamSecurityExceptionHandler;
import com.bms.platform.shared.config.SharedConfig;
import com.bms.platform.shared.error.GlobalExceptionHandler;
import com.bms.platform.shared.mybatis.MybatisPlusConfig;
import com.bms.platform.shared.tenant.TenantContext;
import com.bms.platform.shared.web.IdempotencyKeyFilter;
import com.bms.platform.shared.web.TenantContextFilter;
import com.bms.platform.shared.web.TraceIdFilter;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Set;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;

/**
 * T50 验收（H2 + MockMvc）：画面增删改查、草稿与发布、模板画面运行时按设备解析语义键、
 * 图元库与文件上传。
 */
@SpringBootTest(classes = GraphicIntegrationTest.TestApplication.class, properties = {
        "spring.datasource.url=jdbc:h2:mem:bms_graphic;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.sql.init.mode=never",
        "spring.flyway.enabled=false",
        "bms.graphic.file-dir=${java.io.tmpdir}/bms-graphic-test"
})
@AutoConfigureMockMvc(addFilters = false)
@Sql(scripts = "/graphic-test-schema.sql")
class GraphicIntegrationTest {

    private static final long PROJECT_ID = 1L;

    private static final long USER_ID = 1001L;

    private static final long AHU_1 = 5001L;

    private static final long AHU_2 = 5002L;

    private static final long AHU_1_SUPPLY_TEMP = 9001L;

    private static final long AHU_1_RETURN_TEMP = 9002L;

    private static final long AHU_2_SUPPLY_TEMP = 9003L;

    private static final long AHU_2_RETURN_TEMP = 9004L;

    private static final String TEMPLATE_CONTENT = """
            {"width":800,"height":600,"elements":[
              {"id":"e1","type":"TEXT","x":10,"y":10,"text":"送风温度",
               "bindings":[{"semanticKey":"supply-air-temp-sensor","property":"value"}]},
              {"id":"e2","type":"SYMBOL","symbolCode":"fan","x":200,"y":10,
               "bindings":[{"semanticKey":"return-air-temp-sensor","property":"value"}]}
            ]}
            """;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        TenantContext.set(PROJECT_ID, USER_ID);
        signIn(USER_ID, GraphicPermissionCodes.GRAPHIC_READ, GraphicPermissionCodes.GRAPHIC_WRITE,
                GraphicPermissionCodes.SYMBOL_READ, GraphicPermissionCodes.SYMBOL_WRITE,
                GraphicPermissionCodes.FILE_UPLOAD);
        jdbcTemplate.update("DELETE FROM graphic");
        jdbcTemplate.update("DELETE FROM symbol");
        jdbcTemplate.update("DELETE FROM sys_file");
        jdbcTemplate.update("DELETE FROM point");
        jdbcTemplate.update("DELETE FROM equipment");

        jdbcTemplate.update("INSERT INTO equipment (id, project_id, code, name, equip_type, deleted) "
                + "VALUES (?, ?, 'AHU-01', '一号空调箱', 'ahu', FALSE)", AHU_1, PROJECT_ID);
        jdbcTemplate.update("INSERT INTO equipment (id, project_id, code, name, equip_type, deleted) "
                + "VALUES (?, ?, 'AHU-02', '二号空调箱', 'ahu', FALSE)", AHU_2, PROJECT_ID);
        insertPoint(AHU_1_SUPPLY_TEMP, AHU_1, "supply-air-temp-sensor");
        insertPoint(AHU_1_RETURN_TEMP, AHU_1, "return-air-temp-sensor");
        insertPoint(AHU_2_SUPPLY_TEMP, AHU_2, "supply-air-temp-sensor");
        insertPoint(AHU_2_RETURN_TEMP, AHU_2, "return-air-temp-sensor");
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
    }

    /** 验收：同一张空调箱模板画面，传入两台设备 ID 时解析出各自的点位。 */
    @Test
    void templateRuntimeShouldResolvePointsPerEquipment() throws Exception {
        long graphicId = createTemplateGraphic();
        mockMvc.perform(post("/api/v1/graphics/" + graphicId + ":publish"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.publishedVersion").value(1));

        mockMvc.perform(get("/api/v1/graphics/" + graphicId + "/runtime")
                        .param("equipId", Long.toString(AHU_1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.publishedVersion").value(1))
                .andExpect(jsonPath("$.bindings[0].elementId").value("e1"))
                .andExpect(jsonPath("$.bindings[0].semanticKey").value("supply-air-temp-sensor"))
                .andExpect(jsonPath("$.bindings[0].pointId").value(Long.toString(AHU_1_SUPPLY_TEMP)))
                .andExpect(jsonPath("$.bindings[1].pointId").value(Long.toString(AHU_1_RETURN_TEMP)));

        mockMvc.perform(get("/api/v1/graphics/" + graphicId + "/runtime")
                        .param("equipId", Long.toString(AHU_2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bindings[0].pointId").value(Long.toString(AHU_2_SUPPLY_TEMP)))
                .andExpect(jsonPath("$.bindings[1].pointId").value(Long.toString(AHU_2_RETURN_TEMP)));
    }

    /** 草稿修改不影响运行态；再次发布后运行态切换。 */
    @Test
    void draftChangesShouldNotAffectPublishedRuntime() throws Exception {
        long graphicId = createTemplateGraphic();
        mockMvc.perform(post("/api/v1/graphics/" + graphicId + ":publish"))
                .andExpect(status().isOk());

        String changedDraft = """
                {"width":800,"height":600,"elements":[
                  {"id":"e1","type":"TEXT","text":"送风温度",
                   "bindings":[{"semanticKey":"supply-air-temp-sensor"}]}
                ]}
                """;
        mockMvc.perform(put("/api/v1/graphics/" + graphicId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"空调箱模板\",\"kind\":\"EQUIP_TEMPLATE\","
                                + "\"equipType\":\"ahu\",\"draftContent\":" + changedDraft + "}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/graphics/" + graphicId + "/runtime")
                        .param("equipId", Long.toString(AHU_1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.publishedVersion").value(1))
                .andExpect(jsonPath("$.bindings.length()").value(2));

        mockMvc.perform(post("/api/v1/graphics/" + graphicId + ":publish"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.publishedVersion").value(2));

        mockMvc.perform(get("/api/v1/graphics/" + graphicId + "/runtime")
                        .param("equipId", Long.toString(AHU_1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.publishedVersion").value(2))
                .andExpect(jsonPath("$.bindings.length()").value(1));
    }

    /** 模板画面只能绑定语义键，自定义画面只能绑定点位。 */
    @Test
    void bindingStyleShouldMatchGraphicKind() throws Exception {
        String content = """
                {"width":100,"height":100,"elements":[
                  {"id":"e1","type":"TEXT","bindings":[{"pointId":"9001"}]}
                ]}
                """;
        mockMvc.perform(post("/api/v1/graphics")
                        .header("Idempotency-Key", "gfx-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"空调箱模板\",\"kind\":\"EQUIP_TEMPLATE\","
                                + "\"equipType\":\"ahu\",\"draftContent\":" + content + "}"))
                .andExpect(status().isUnprocessableEntity());

        String semanticContent = """
                {"width":100,"height":100,"elements":[
                  {"id":"e1","type":"TEXT","bindings":[{"semanticKey":"run-sensor"}]}
                ]}
                """;
        mockMvc.perform(post("/api/v1/graphics")
                        .header("Idempotency-Key", "gfx-2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"自定义画面\",\"kind\":\"CUSTOM\","
                                + "\"draftContent\":" + semanticContent + "}"))
                .andExpect(status().isUnprocessableEntity());
    }

    /** 设备上缺少模板画面要求的语义键时，运行态返回 422 并指出缺失的键。 */
    @Test
    void runtimeShouldRejectMissingSemanticKey() throws Exception {
        jdbcTemplate.update("DELETE FROM point WHERE semantic_key = 'return-air-temp-sensor' "
                + "AND equip_id = ?", AHU_1);
        long graphicId = createTemplateGraphic();
        mockMvc.perform(post("/api/v1/graphics/" + graphicId + ":publish"))
                .andExpect(status().isOk());

        String body = mockMvc.perform(get("/api/v1/graphics/" + graphicId + "/runtime")
                        .param("equipId", Long.toString(AHU_1)))
                .andExpect(status().isUnprocessableEntity())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(body).contains("return-air-temp-sensor");
    }

    /** 模板画面运行时必须传 equipId；设备类型不匹配时拒绝解析。 */
    @Test
    void runtimeShouldRequireMatchingEquipment() throws Exception {
        long graphicId = createTemplateGraphic();
        mockMvc.perform(post("/api/v1/graphics/" + graphicId + ":publish"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/graphics/" + graphicId + "/runtime"))
                .andExpect(status().isUnprocessableEntity());

        jdbcTemplate.update("UPDATE equipment SET equip_type = 'fcu' WHERE id = ?", AHU_1);
        mockMvc.perform(get("/api/v1/graphics/" + graphicId + "/runtime")
                        .param("equipId", Long.toString(AHU_1)))
                .andExpect(status().isUnprocessableEntity());
    }

    /** 自定义画面：运行时校验点位仍属于当前项目。 */
    @Test
    void customRuntimeShouldResolvePointIds() throws Exception {
        String content = """
                {"width":200,"height":100,"elements":[
                  {"id":"e1","type":"TEXT","bindings":[{"pointId":"%d"}]},
                  {"id":"e2","type":"TEXT","bindings":[{"pointId":"999999"}]}
                ]}
                """.formatted(AHU_1_SUPPLY_TEMP);
        String body = mockMvc.perform(post("/api/v1/graphics")
                        .header("Idempotency-Key", "gfx-custom")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"自定义画面\",\"kind\":\"CUSTOM\",\"draftContent\":"
                                + content + "}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long graphicId = Long.parseLong(JsonPath.read(body, "$.id"));

        mockMvc.perform(post("/api/v1/graphics/" + graphicId + ":publish"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/graphics/" + graphicId + "/runtime"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("999999")));

        mockMvc.perform(put("/api/v1/graphics/" + graphicId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"自定义画面\",\"kind\":\"CUSTOM\",\"draftContent\":"
                                + content.replace("999999", Long.toString(AHU_2_SUPPLY_TEMP)) + "}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/graphics/" + graphicId + ":publish"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/graphics/" + graphicId + "/runtime"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bindings.length()").value(2))
                .andExpect(jsonPath("$.bindings[1].pointId").value(Long.toString(AHU_2_SUPPLY_TEMP)));
    }

    /** 没有草稿不能发布；已发布画面不能删除；草稿画面可删除。 */
    @Test
    void publishAndDeleteRules() throws Exception {
        String body = mockMvc.perform(post("/api/v1/graphics")
                        .header("Idempotency-Key", "gfx-empty")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"空画面\",\"kind\":\"CUSTOM\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long emptyId = Long.parseLong(JsonPath.read(body, "$.id"));
        mockMvc.perform(post("/api/v1/graphics/" + emptyId + ":publish"))
                .andExpect(status().isUnprocessableEntity());

        long publishedId = createTemplateGraphic();
        mockMvc.perform(post("/api/v1/graphics/" + publishedId + ":publish"))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/v1/graphics/" + publishedId))
                .andExpect(status().isUnprocessableEntity());

        mockMvc.perform(delete("/api/v1/graphics/" + emptyId))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/graphics/" + emptyId))
                .andExpect(status().isNotFound());
    }

    /** 内置模板画面：首次导入创建空调箱/新风机/冷站总图，重复调用幂等且立即可运行。 */
    @Test
    void builtinTemplatesShouldBeImportedOnceAndReadyToRender() throws Exception {
        insertPoint(9005, AHU_1, "supply-air-run-sensor");
        insertPoint(9006, AHU_1, "supply-air-fault-sensor");
        insertPoint(9007, AHU_1, "supply-air-temp-sp");

        String body = mockMvc.perform(post("/api/v1/graphics/builtin-templates"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].equipType").value("ahu"))
                .andExpect(jsonPath("$[0].publishedVersion").value(1))
                .andExpect(jsonPath("$[2].kind").value("CUSTOM"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        long ahuId = Long.parseLong(JsonPath.read(body, "$[0].id").toString());

        mockMvc.perform(post("/api/v1/graphics/builtin-templates"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3));
        mockMvc.perform(get("/api/v1/graphics"))
                .andExpect(jsonPath("$.total").value(3));

        mockMvc.perform(get("/api/v1/graphics/" + ahuId + "/runtime")
                        .param("equipId", Long.toString(AHU_1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bindings.length()").value(6));
    }

    /** 图元库：内置图元与项目图元一起返回；编码重复返回 409。 */
    @Test
    void symbolsShouldIncludeBuiltInAndProjectOnes() throws Exception {
        jdbcTemplate.update("INSERT INTO symbol (id, project_id, code, name, svg, version) "
                + "VALUES (1, NULL, 'fan', '风机', '<svg/>', 0)");
        mockMvc.perform(post("/api/v1/symbols")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"pump\",\"name\":\"水泵\",\"category\":\"hvac\","
                                + "\"svg\":\"<svg/>\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("pump"));

        mockMvc.perform(get("/api/v1/symbols"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].code").value("fan"))
                .andExpect(jsonPath("$[1].code").value("pump"));

        mockMvc.perform(post("/api/v1/symbols")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"pump\",\"name\":\"水泵\",\"svg\":\"<svg/>\"}"))
                .andExpect(status().isConflict());
    }

    /** 文件上传后返回 fileId 与可访问的 url。 */
    @Test
    void uploadShouldStoreFileAndServeItBack() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "floor-1.png", "image/png",
                new byte[] {1, 2, 3, 4});
        String body = mockMvc.perform(multipart("/api/v1/files").file(file))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.url").exists())
                .andReturn().getResponse().getContentAsString();
        String fileId = JsonPath.read(body, "$.fileId");

        mockMvc.perform(get("/api/v1/files/" + fileId))
                .andExpect(status().isOk())
                .andExpect(result -> assertThat(result.getResponse().getContentLength())
                        .isEqualTo(4));
    }

    /** 画面列表按 kind 过滤并分页。 */
    @Test
    void listShouldFilterByKind() throws Exception {
        createTemplateGraphic();
        mockMvc.perform(get("/api/v1/graphics").param("kind", "CUSTOM"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));
        mockMvc.perform(get("/api/v1/graphics").param("kind", "EQUIP_TEMPLATE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].equipType").value("ahu"));
    }

    private long createTemplateGraphic() throws Exception {
        String body = mockMvc.perform(post("/api/v1/graphics")
                        .header("Idempotency-Key", "gfx-template")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"空调箱模板\",\"kind\":\"EQUIP_TEMPLATE\","
                                + "\"equipType\":\"ahu\",\"draftContent\":" + TEMPLATE_CONTENT + "}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.publishedVersion").value(0))
                .andReturn().getResponse().getContentAsString();
        return Long.parseLong(JsonPath.read(body, "$.id"));
    }

    private void insertPoint(long id, long equipId, String semanticKey) {
        jdbcTemplate.update("INSERT INTO point (id, project_id, code, name, equip_id, value_type, unit, "
                        + "semantic_key, deleted) VALUES (?, ?, ?, ?, ?, 'ANALOG', '°C', ?, FALSE)",
                id, PROJECT_ID, "P" + id, "P" + id, equipId, semanticKey);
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

    @org.springframework.boot.SpringBootConfiguration
    @EnableAutoConfiguration
    @MapperScan({"com.bms.platform.graphic.infra.mapper", "com.bms.platform.asset.infra.mapper"})
    @EnableConfigurationProperties(GraphicProperties.class)
    @EnableMethodSecurity
    @Import({SharedConfig.class, MybatisPlusConfig.class, GlobalExceptionHandler.class,
            IamSecurityExceptionHandler.class, IdempotencyKeyFilter.class, TraceIdFilter.class,
            TenantContextFilter.class, GraphicController.class, SymbolController.class,
            FileController.class, GraphicService.class, GraphicRuntimeService.class,
            SymbolService.class, StoredFileService.class, GraphicAccessGuard.class,
            BuiltinGraphicCatalog.class,
            AssetEquipPointLookup.class, AssetPointLookup.class})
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
    }
}
