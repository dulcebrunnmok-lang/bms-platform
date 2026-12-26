package com.bms.platform.asset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bms.platform.asset.api.AssetErrorCode;
import com.bms.platform.asset.app.EquipmentCommand;
import com.bms.platform.asset.app.EquipmentService;
import com.bms.platform.asset.app.RelationCommand;
import com.bms.platform.asset.app.RelationService;
import com.bms.platform.asset.app.SpaceCommand;
import com.bms.platform.asset.app.SpaceService;
import com.bms.platform.asset.app.view.EquipmentView;
import com.bms.platform.asset.app.view.RelationView;
import com.bms.platform.asset.app.view.SpaceView;
import com.bms.platform.asset.domain.EntityKind;
import com.bms.platform.asset.domain.RelationType;
import com.bms.platform.asset.domain.SpaceType;
import com.bms.platform.iam.api.DataScopeService;
import com.bms.platform.iam.api.ProjectInfo;
import com.bms.platform.iam.api.ProjectInfoProvider;
import com.bms.platform.iam.api.SpacePathLookup;
import com.bms.platform.shared.config.SharedConfig;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.error.GlobalExceptionHandler;
import com.bms.platform.shared.mybatis.MybatisPlusConfig;
import com.bms.platform.shared.tenant.TenantContext;
import com.bms.platform.shared.web.IdempotencyKeyFilter;
import com.bms.platform.shared.web.PageParams;
import com.bms.platform.shared.web.PageResult;
import com.bms.platform.shared.web.TenantContextFilter;
import com.bms.platform.shared.web.TraceIdFilter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * T11 验收（H2 + MyBatis-Plus + 数据权限）：
 * <ul>
 *   <li>空间树物化路径与移动子树后 path/depth 全部正确；</li>
 *   <li>领域不变量 5：空间树、设备组成关系不允许形成环；</li>
 *   <li>领域不变量 8：跨实体引用必须属于同一个项目；</li>
 *   <li>查询按数据权限（项目 + 空间子树）过滤；</li>
 *   <li>实现 IAM 的 SpacePathLookup 与 ProjectInfoProvider。</li>
 * </ul>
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
class AssetIntegrationTest {

    private static final long PROJECT_ID = 1L;

    private static final long OTHER_PROJECT_ID = 2L;

    private static final long USER_ID = 1001L;

    private static final long LIMITED_USER_ID = 1002L;

    /** 数据权限限定到该空间子树的测试空间（project 1）。 */
    private static final long LIMITED_ROOT_SPACE_ID = 10L;

    @Autowired
    private SpaceService spaceService;

    @Autowired
    private EquipmentService equipmentService;

    @Autowired
    private RelationService relationService;

    @Autowired
    private SpacePathLookup spacePathLookup;

    @Autowired
    private ProjectInfoProvider projectInfoProvider;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        insertProject(PROJECT_ID, "p1", "项目一");
        insertProject(OTHER_PROJECT_ID, "p2", "项目二");
        // 固定 ID 的空间树：10(SITE) 下 11(BUILDING)；20 为另一个 SITE
        insertSpace(10L, PROJECT_ID, null, "SITE", "SITE-10", "/10/", 1);
        insertSpace(11L, PROJECT_ID, 10L, "BUILDING", "B-11", "/10/11/", 2);
        insertSpace(20L, PROJECT_ID, null, "SITE", "SITE-20", "/20/", 1);
        // 其他项目的空间，用于跨项目引用校验
        insertSpace(90L, OTHER_PROJECT_ID, null, "SITE", "P2-SITE", "/90/", 1);
        insertEquipment(5001L, PROJECT_ID, "AHU-10", 10L);
        insertEquipment(5002L, PROJECT_ID, "AHU-20", 20L);

        TenantContext.set(PROJECT_ID, USER_ID);
        signIn(USER_ID);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
    }

    @Test
    void create_whenRootTypeIsNotSite_shouldReject() {
        assertThatThrownBy(() -> createSpace(SpaceType.BUILDING, "B-ROOT", null))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(AssetErrorCode.SPACE_TYPE_NOT_ALLOWED));
    }

    @Test
    void create_shouldGenerateMaterializedPathAndDepth() {
        SpaceView site = createSpace(SpaceType.SITE, "SITE-A", null);
        SpaceView building = createSpace(SpaceType.BUILDING, "B-A", site.id());
        SpaceView floor = createSpace(SpaceType.FLOOR, "F-A", building.id());

        assertThat(site.path()).isEqualTo("/" + site.id() + "/");
        assertThat(site.depth()).isEqualTo(1);
        assertThat(building.path()).isEqualTo("/" + site.id() + "/" + building.id() + "/");
        assertThat(building.depth()).isEqualTo(2);
        assertThat(floor.path()).isEqualTo("/" + site.id() + "/" + building.id() + "/" + floor.id() + "/");
        assertThat(floor.depth()).isEqualTo(3);
    }

    @Test
    void move_shouldRewriteEntireSubtreePathsAndDepths() {
        SpaceView siteA = createSpace(SpaceType.SITE, "SITE-M1", null);
        SpaceView building = createSpace(SpaceType.BUILDING, "B-M1", siteA.id());
        SpaceView floor = createSpace(SpaceType.FLOOR, "F-M1", building.id());
        SpaceView room = createSpace(SpaceType.ROOM, "R-M1", floor.id());
        SpaceView siteB = createSpace(SpaceType.SITE, "SITE-M2", null);

        spaceService.move(PROJECT_ID, building.id(), siteB.id(), 7);

        String buildingPath = "/" + siteB.id() + "/" + building.id() + "/";
        String floorPath = buildingPath + floor.id() + "/";
        String roomPath = floorPath + room.id() + "/";
        assertThat(spaceService.get(PROJECT_ID, building.id()).path()).isEqualTo(buildingPath);
        assertThat(spaceService.get(PROJECT_ID, building.id()).depth()).isEqualTo(2);
        assertThat(spaceService.get(PROJECT_ID, building.id()).sortNo()).isEqualTo(7);
        assertThat(spaceService.get(PROJECT_ID, floor.id()).path()).isEqualTo(floorPath);
        assertThat(spaceService.get(PROJECT_ID, floor.id()).depth()).isEqualTo(3);
        assertThat(spaceService.get(PROJECT_ID, room.id()).path()).isEqualTo(roomPath);
        assertThat(spaceService.get(PROJECT_ID, room.id()).depth()).isEqualTo(4);
        // 原位置只剩自己
        assertThat(spaceService.tree(PROJECT_ID, siteA.id())).hasSize(1);

        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT path, depth FROM space WHERE project_id = ? AND id IN (?, ?, ?) ORDER BY depth",
                PROJECT_ID, building.id(), floor.id(), room.id());
        assertThat(rows).extracting(row -> row.get("path")).containsExactly(buildingPath, floorPath, roomPath);
    }

    @Test
    void move_whenTargetIsOwnDescendant_shouldReject() {
        SpaceView site = createSpace(SpaceType.SITE, "SITE-C1", null);
        SpaceView building = createSpace(SpaceType.BUILDING, "B-C1", site.id());
        SpaceView floor = createSpace(SpaceType.FLOOR, "F-C1", building.id());

        assertThatThrownBy(() -> spaceService.move(PROJECT_ID, site.id(), floor.id(), null))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(AssetErrorCode.SPACE_MOVE_INTO_SUBTREE));
    }

    @Test
    void move_whenSubtreeDepthExceeded_shouldReject() {
        SpaceView siteA = createSpace(SpaceType.SITE, "SITE-D1", null);
        SpaceView buildingA = createSpace(SpaceType.BUILDING, "B-D1", siteA.id());
        SpaceView floorA = createSpace(SpaceType.FLOOR, "F-D1", buildingA.id());
        SpaceView zoneA = createSpace(SpaceType.ZONE, "Z-D1", floorA.id());
        SpaceView nestedZone = createSpace(SpaceType.ZONE, "Z-D2", zoneA.id());
        createSpace(SpaceType.ROOM, "R-D1", nestedZone.id());

        SpaceView siteB = createSpace(SpaceType.SITE, "SITE-D2", null);
        SpaceView buildingB = createSpace(SpaceType.BUILDING, "B-D2", siteB.id());
        SpaceView floorB = createSpace(SpaceType.FLOOR, "F-D2", buildingB.id());
        SpaceView zoneB = createSpace(SpaceType.ZONE, "Z-D3", floorB.id());

        // zoneA(4) 的子树最深到 6，移动到 zoneB(4) 下会变成 7 层
        assertThatThrownBy(() -> spaceService.move(PROJECT_ID, zoneA.id(), zoneB.id(), null))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(AssetErrorCode.SPACE_DEPTH_EXCEEDED));
    }

    @Test
    void createEquipment_whenSpaceBelongsToAnotherProject_shouldReject() {
        // 不变量 8：跨实体引用必须属于同一个 project_id（9001 属于项目 2）
        assertThatThrownBy(() -> createEquipment("X-AHU", 90L, null))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(AssetErrorCode.SPACE_NOT_FOUND));
    }

    @Test
    void updateEquipment_whenCompositionFormsCycle_shouldReject() {
        // 不变量 5：设备组成关系不允许形成环
        SpaceView site = createSpace(SpaceType.SITE, "SITE-E1", null);
        EquipmentView parent = createEquipment("AHU-E1", site.id(), null);
        EquipmentView child = createEquipment("AHU-E2", site.id(), parent.id());

        EquipmentCommand command = new EquipmentCommand("AHU-E1", "AHU-E1", "ahu", null, site.id(), child.id(),
                null, null, null, null, null, null, null, List.of(), null, parent.version());

        assertThatThrownBy(() -> equipmentService.update(PROJECT_ID, parent.id(), command))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(AssetErrorCode.EQUIPMENT_PARENT_CYCLE));
    }

    @Test
    void deleteSpace_whenHasChildren_shouldReject() {
        assertThatThrownBy(() -> spaceService.delete(PROJECT_ID, 10L))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(AssetErrorCode.SPACE_HAS_CHILDREN));
    }

    @Test
    void listSpaces_whenDataScopeLimitsToSubtree_shouldOnlyReturnVisibleSpaces() {
        signIn(LIMITED_USER_ID);

        PageResult<SpaceView> page = spaceService.list(PROJECT_ID, PageParams.of(1, 20, null), null, null);

        assertThat(page.items()).extracting(SpaceView::id).containsExactly(10L, 11L);
        assertThat(page.total()).isEqualTo(2);

        signIn(USER_ID);
        assertThat(spaceService.list(PROJECT_ID, PageParams.of(1, 20, null), null, null).items())
                .extracting(SpaceView::id)
                .contains(10L, 11L, 20L);
    }

    @Test
    void listEquipments_whenDataScopeLimitsToSubtree_shouldOnlyReturnVisibleEquipments() {
        signIn(LIMITED_USER_ID);

        PageResult<EquipmentView> page = equipmentService.list(PROJECT_ID, PageParams.of(1, 20, null), null, null, null, null);

        assertThat(page.items()).extracting(EquipmentView::id).containsExactly(5001L);
    }

    @Test
    void listEquipments_whenKeywordProvided_shouldFilterBeforePagination() {
        PageResult<EquipmentView> result = equipmentService.list(PROJECT_ID, PageParams.of(1, 20, null),
                null, null, null, "AHU-10");

        assertThat(result.total()).isEqualTo(1);
        assertThat(result.items()).extracting(EquipmentView::id).containsExactly(5001L);
    }

    @Test
    void createRelation_whenDuplicate_shouldReject() {
        RelationCommand command = new RelationCommand(EntityKind.SPACE, 10L, RelationType.SERVES,
                EntityKind.SPACE, 20L);
        RelationView created = relationService.create(PROJECT_ID, command);
        assertThat(created.relType()).isEqualTo(RelationType.SERVES);

        assertThatThrownBy(() -> relationService.create(PROJECT_ID, command))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(AssetErrorCode.RELATION_EXISTS));
    }

    @Test
    void createRelation_whenReferencingEntityOfAnotherProject_shouldReject() {
        // 不变量 8：目标设备 9101 属于项目 2
        jdbcTemplate.update("INSERT INTO equipment (id, project_id, code, name, equip_type, space_id, version, "
                + "deleted) VALUES (9101, ?, 'P2-AHU', 'P2-AHU', 'ahu', 90, 0, FALSE)", OTHER_PROJECT_ID);

        assertThatThrownBy(() -> relationService.create(PROJECT_ID,
                new RelationCommand(EntityKind.SPACE, 10L, RelationType.FEEDS, EntityKind.EQUIPMENT, 9101L)))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(AssetErrorCode.EQUIPMENT_NOT_FOUND));
    }

    @Test
    void createRelation_whenSourceEqualsTarget_shouldReject() {
        assertThatThrownBy(() -> relationService.create(PROJECT_ID,
                new RelationCommand(EntityKind.SPACE, 10L, RelationType.SERVES, EntityKind.SPACE, 10L)))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(AssetErrorCode.RELATION_INVALID));
    }

    @Test
    void spacePathLookup_shouldReturnMaterializedPathWithinProject() {
        assertThat(spacePathLookup.pathOf(PROJECT_ID, 11L)).contains("/10/11/");
        assertThat(spacePathLookup.pathOf(PROJECT_ID, 90L)).isEmpty();
    }

    @Test
    void projectInfoProvider_shouldReturnProjectMetadata() {
        Optional<ProjectInfo> info = projectInfoProvider.find(PROJECT_ID);

        assertThat(info).isPresent();
        assertThat(info.orElseThrow().code()).isEqualTo("p1");
        assertThat(info.orElseThrow().name()).isEqualTo("项目一");
        assertThat(projectInfoProvider.find(999L)).isEmpty();
    }

    @Test
    void createSpace_viaApi_shouldReturnStringIdAndMaterializedPath() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/spaces")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "type", "SITE",
                                "code", "SITE-API",
                                "name", "接口园区"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isString())
                .andExpect(jsonPath("$.type").value("SITE"))
                .andExpect(jsonPath("$.depth").value(1))
                .andReturn();

        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        String id = body.get("id").asText();
        assertThat(body.get("path").asText()).isEqualTo("/" + id + "/");

        mockMvc.perform(get("/api/v1/spaces/tree"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.code == 'SITE-API')]").isNotEmpty());
    }

    @Test
    void moveSpace_viaApi_shouldRewriteSubtreePaths() throws Exception {
        SpaceView siteA = createSpace(SpaceType.SITE, "SITE-API-A", null);
        SpaceView building = createSpace(SpaceType.BUILDING, "B-API", siteA.id());
        SpaceView siteB = createSpace(SpaceType.SITE, "SITE-API-B", null);

        mockMvc.perform(post("/api/v1/spaces/" + building.id() + ":move")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("newParentId", String.valueOf(siteB.id())))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.parentId").value(String.valueOf(siteB.id())))
                .andExpect(jsonPath("$.path").value("/" + siteB.id() + "/" + building.id() + "/"));
    }

    private SpaceView createSpace(SpaceType type, String code, Long parentId) {
        return spaceService.create(PROJECT_ID, new SpaceCommand(type, code, code, parentId, 0, null, null, null,
                List.of("marker"), null, null));
    }

    private EquipmentView createEquipment(String code, long spaceId, Long parentId) {
        return equipmentService.create(PROJECT_ID, new EquipmentCommand(code, code, "ahu", null, spaceId, parentId,
                null, null, null, null, null, null, null, List.of("supply"), null, null));
    }

    private void insertProject(long id, String code, String name) {
        jdbcTemplate.update("INSERT INTO project (id, code, name, timezone, status, created_at, updated_at, version) "
                        + "VALUES (?, ?, ?, 'Asia/Shanghai', 'ACTIVE', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0)",
                id, code, name);
    }

    private void insertSpace(long id, long projectId, Long parentId, String type, String code, String path, int depth) {
        jdbcTemplate.update("INSERT INTO space (id, project_id, parent_id, type, code, name, path, depth, version, "
                        + "deleted) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0, FALSE)",
                id, projectId, parentId, type, code, code, path, depth);
    }

    private void insertEquipment(long id, long projectId, String code, long spaceId) {
        jdbcTemplate.update("INSERT INTO equipment (id, project_id, code, name, equip_type, space_id, version, deleted) "
                + "VALUES (?, ?, ?, ?, 'ahu', ?, 0, FALSE)", id, projectId, code, code, spaceId);
    }

    private void signIn(long userId) {
        Instant now = Instant.now();
        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "HS256")
                .subject(Long.toString(userId))
                .issuedAt(now)
                .expiresAt(now.plusSeconds(600))
                .build();
        // 单参构造器不会把 token 标记为已认证，这里显式传入 authorities
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt, List.of(), "test"));
    }

    /**
     * 只加载资产模块与公共基础组件；数据权限用测试替身实现（真实实现在 IAM 模块，
     * 资产测试不启动 IAM，避免带入登录/刷新链路）。
     */
    @SpringBootApplication(scanBasePackages = "com.bms.platform.asset")
    @Import({SharedConfig.class, MybatisPlusConfig.class, GlobalExceptionHandler.class,
            TraceIdFilter.class, TenantContextFilter.class, IdempotencyKeyFilter.class})
    static class TestApplication {

        @Bean
        DataScopeService dataScopeService(SpacePathLookup spacePathLookup) {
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
                    if (userId == LIMITED_USER_ID && projectId == PROJECT_ID) {
                        return Set.of(LIMITED_ROOT_SPACE_ID);
                    }
                    return Set.of();
                }

                @Override
                public boolean isSpaceVisible(long userId, long projectId, long spaceId) {
                    if (userId != LIMITED_USER_ID) {
                        return true;
                    }
                    if (projectId != PROJECT_ID) {
                        return false;
                    }
                    Optional<String> path = spacePathLookup.pathOf(projectId, spaceId);
                    Optional<String> rootPath = spacePathLookup.pathOf(projectId, LIMITED_ROOT_SPACE_ID);
                    return path.isPresent() && rootPath.isPresent() && path.get().startsWith(rootPath.get());
                }
            };
        }
    }
}
