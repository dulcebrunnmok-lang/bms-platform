package com.bms.platform.asset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bms.platform.asset.api.AssetErrorCode;
import com.bms.platform.asset.api.PointWriteGuard;
import com.bms.platform.asset.app.DictionaryService;
import com.bms.platform.asset.app.PointCommand;
import com.bms.platform.asset.app.PointService;
import com.bms.platform.asset.app.TagSemanticService;
import com.bms.platform.asset.app.view.PointView;
import com.bms.platform.asset.domain.AcquireMode;
import com.bms.platform.asset.domain.PointSourceType;
import com.bms.platform.asset.domain.PointValueType;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.tenant.TenantContext;
import com.bms.platform.shared.web.PageParams;
import com.bms.platform.shared.web.PageResult;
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
 * T12 验收（H2）：
 * <ul>
 *   <li>不变量 1：value_type 不可修改；</li>
 *   <li>不变量 2：FIELD 必须配置通信设备与地址，VIRTUAL 必须配置表达式且不允许循环引用；</li>
 *   <li>不变量 3：writable=false 的点位拒绝控制指令；</li>
 *   <li>不变量 10：删除只做软删除；</li>
 *   <li>不变量 11：标签变更后同一事务重算 semantic_key 与 brick_class；</li>
 *   <li>semantic_key 顺序、过滤条件、数据权限与字典接口。</li>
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
class PointIntegrationTest {

    private static final long PROJECT_ID = 1L;

    private static final long OTHER_PROJECT_ID = 2L;

    private static final long USER_ID = 1001L;

    private static final long LIMITED_USER_ID = 1002L;

    private static final long LIMITED_ROOT_SPACE_ID = 10L;

    private static final long FAN_EQUIPMENT_ID = 6001L;

    @Autowired
    private PointService pointService;

    @Autowired
    private PointWriteGuard pointWriteGuard;

    @Autowired
    private TagSemanticService tagSemanticService;

    @Autowired
    private DictionaryService dictionaryService;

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
        insertSpace(10L, PROJECT_ID, null, "SITE", "/10/", 1);
        insertSpace(11L, PROJECT_ID, 10L, "BUILDING", "/10/11/", 2);
        insertSpace(20L, PROJECT_ID, null, "SITE", "/20/", 1);
        jdbcTemplate.update("INSERT INTO equipment (id, project_id, code, name, equip_type, space_id, version, "
                + "deleted) VALUES (?, ?, 'FAN-6001', '风机', 'fan', 10, 0, FALSE)", FAN_EQUIPMENT_ID, PROJECT_ID);
        insertTopology();

        TenantContext.set(PROJECT_ID, USER_ID);
        signIn(USER_ID);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
    }

    @Test
    void createFieldPoint_shouldComputeSemanticKeyAndBrickClass() {
        PointView point = pointService.create(PROJECT_ID,
                fieldCommand("P-SAT", 10L, null, List.of("supply", "air", "temp", "sensor")));

        assertThat(point.semanticKey()).isEqualTo("supply-air-temp-sensor");
        assertThat(point.brickClass()).isEqualTo("Supply_Air_Temperature_Sensor");
        assertThat(point.spaceId()).isEqualTo(10L);
        assertThat(point.writable()).isFalse();
        assertThat(point.enabled()).isTrue();
    }

    @Test
    void createFieldPoint_whenAddressMissing_shouldReject() {
        PointCommand command = new PointCommand("P-NO-ADDR", "P-NO-ADDR", null, 10L,
                PointSourceType.FIELD, PointValueType.ANALOG, 7001L, null, null, null, "degC", 1,
                null, null, null, AcquireMode.POLL, 60, 0.1, 900, false, null, List.of(), null, true, null);

        assertThatThrownBy(() -> pointService.create(PROJECT_ID, command))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(AssetErrorCode.POINT_FIELD_ADDRESS_REQUIRED));
    }

    @Test
    void createFieldPoint_whenFieldDeviceMissing_shouldReject() {
        PointCommand command = new PointCommand("P-NO-DEV", "P-NO-DEV", null, 10L,
                PointSourceType.FIELD, PointValueType.ANALOG, null, address(), null, null, "degC", 1,
                null, null, null, AcquireMode.POLL, 60, 0.1, 900, false, null, List.of(), null, true, null);

        assertThatThrownBy(() -> pointService.create(PROJECT_ID, command))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(AssetErrorCode.POINT_FIELD_ADDRESS_REQUIRED));
    }

    @Test
    void createVirtualPoint_whenExpressionMissing_shouldReject() {
        PointCommand command = new PointCommand("P-V-NOEXPR", "P-V-NOEXPR", null, 10L,
                PointSourceType.VIRTUAL, PointValueType.ANALOG, null, null, "  ", null, null, null,
                null, null, null, null, null, null, null, false, null, List.of(), null, true, null);

        assertThatThrownBy(() -> pointService.create(PROJECT_ID, command))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(AssetErrorCode.POINT_EXPRESSION_REQUIRED));
    }

    @Test
    void createVirtualPoint_whenReferencingPointOfAnotherProject_shouldReject() {
        jdbcTemplate.update("INSERT INTO point (id, project_id, code, name, source_type, value_type, version, "
                + "deleted, enabled) VALUES (9301, ?, 'P2-POINT', 'P2', 'FIELD', 'ANALOG', 0, FALSE, TRUE)",
                OTHER_PROJECT_ID);

        assertThatThrownBy(() -> pointService.create(PROJECT_ID, virtualCommand("P-XPROJ", "${9301}", null)))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(AssetErrorCode.EXPRESSION_REFERENCE_NOT_FOUND));
    }

    @Test
    void updateVirtualPoint_whenExpressionFormsCycle_shouldReject() {
        PointView first = pointService.create(PROJECT_ID, virtualCommand("P-V1", "1", null));
        PointView second = pointService.create(PROJECT_ID, virtualCommand("P-V2", "1", null));

        pointService.update(PROJECT_ID, first.id(), virtualCommand("P-V1", "${" + second.id() + "}", first.version()));

        assertThatThrownBy(() -> pointService.update(PROJECT_ID, second.id(),
                virtualCommand("P-V2", "${" + first.id() + "}", second.version())))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(AssetErrorCode.EXPRESSION_CYCLE));
    }

    @Test
    void updatePoint_whenValueTypeChanged_shouldReject() {
        PointView point = pointService.create(PROJECT_ID,
                fieldCommand("P-TYPE", 10L, null, List.of("temp", "sensor")));
        PointCommand command = new PointCommand("P-TYPE", "P-TYPE", null, 10L,
                PointSourceType.FIELD, PointValueType.DIGITAL, 7001L, address(), null, null, "degC", 1,
                null, null, null, AcquireMode.POLL, 60, 0.1, 900, false, null,
                List.of("temp", "sensor"), null, true, point.version());

        assertThatThrownBy(() -> pointService.update(PROJECT_ID, point.id(), command))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(AssetErrorCode.VALUE_TYPE_IMMUTABLE));
    }

    @Test
    void pointWriteGuard_whenPointNotWritable_shouldReject() {
        PointView point = pointService.create(PROJECT_ID,
                fieldCommand("P-RO", 10L, null, List.of("temp", "sensor")));

        assertThatThrownBy(() -> pointWriteGuard.requireWritable(PROJECT_ID, point.id()))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(AssetErrorCode.POINT_NOT_WRITABLE));
    }

    @Test
    void pointWriteGuard_whenPointWritable_shouldPass() {
        PointView point = pointService.create(PROJECT_ID, new PointCommand("P-RW", "P-RW", null, 10L,
                PointSourceType.FIELD, PointValueType.ANALOG, 7001L, address(), null, null, "degC", 1,
                null, null, null, AcquireMode.POLL, 60, 0.1, 900, true, null,
                List.of("temp", "sensor"), null, true, null));

        pointWriteGuard.requireWritable(PROJECT_ID, point.id());
        assertThat(point.writePolicy()).containsEntry("level", "L3");
    }

    @Test
    void updateTags_shouldRecomputeSemanticKeyAndBrickClassInSameTransaction() {
        PointView point = pointService.create(PROJECT_ID,
                fieldCommand("P-TAGS", 10L, null, List.of("supply", "air", "temp", "sensor")));
        assertThat(point.semanticKey()).isEqualTo("supply-air-temp-sensor");

        PointView updated = pointService.updateTags(PROJECT_ID, point.id(),
                List.of("return", "air", "temp", "sensor"), Map.of("label", "回风温度"));

        assertThat(updated.semanticKey()).isEqualTo("return-air-temp-sensor");
        assertThat(updated.brickClass()).isEqualTo("Return_Air_Temperature_Sensor");
        assertThat(pointService.get(PROJECT_ID, point.id()).semanticKey())
                .isEqualTo("return-air-temp-sensor");
    }

    @Test
    void deletePoint_shouldOnlySoftDeleteAndDisable() {
        PointView point = pointService.create(PROJECT_ID,
                fieldCommand("P-DEL", 10L, null, List.of("temp", "sensor")));

        pointService.delete(PROJECT_ID, point.id());

        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT deleted, enabled FROM point WHERE id = ?", point.id());
        assertThat(row.get("deleted")).isEqualTo(true);
        assertThat(row.get("enabled")).isEqualTo(false);
        assertThatThrownBy(() -> pointService.get(PROJECT_ID, point.id()))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(AssetErrorCode.POINT_NOT_FOUND));
    }

    @Test
    void listPoints_whenDataScopeLimitsToSubtree_shouldOnlyReturnVisiblePoints() {
        pointService.create(PROJECT_ID, fieldCommand("P-VISIBLE", 10L, null, List.of("temp", "sensor")));
        pointService.create(PROJECT_ID, fieldCommand("P-HIDDEN", 20L, null, List.of("temp", "sensor")));

        signIn(LIMITED_USER_ID);
        PageResult<PointView> page = pointService.list(PROJECT_ID, PageParams.of(1, 20, null),
                null, null, null, null, null, null, null);

        assertThat(page.items()).extracting(PointView::code).containsExactly("P-VISIBLE");
    }

    @Test
    void listPoints_shouldFilterBySemanticKeyAndEquipType() {
        PointView direct = pointService.create(PROJECT_ID,
                fieldCommand("P-DIRECT", 10L, null, List.of("temp", "sensor")));
        PointView fanPoint = pointService.create(PROJECT_ID,
                fieldCommand("P-FAN", 10L, FAN_EQUIPMENT_ID, List.of("run", "sensor")));
        assertThat(fanPoint.brickClass()).isEqualTo("Fan_Status");

        PageResult<PointView> bySemanticKey = pointService.list(PROJECT_ID, PageParams.of(1, 20, null),
                null, direct.semanticKey(), null, null, null, null, null);
        assertThat(bySemanticKey.items()).extracting(PointView::id).containsExactly(direct.id());

        PageResult<PointView> byEquipType = pointService.list(PROJECT_ID, PageParams.of(1, 20, null),
                null, null, "fan", null, null, null, null);
        assertThat(byEquipType.items()).extracting(PointView::id).containsExactly(fanPoint.id());
    }

    @Test
    void listPoints_whenKeywordProvided_shouldSearchAllPagesByCodeOrName() {
        pointService.create(PROJECT_ID, fieldCommand("P-SEARCH-TEMP", 10L, null, List.of("temp", "sensor")));
        pointService.create(PROJECT_ID, fieldCommand("P-OTHER", 10L, null, List.of("temp", "sensor")));

        PageResult<PointView> result = pointService.list(PROJECT_ID, PageParams.of(1, 20, null),
                null, null, null, null, null, null, "SEARCH");

        assertThat(result.total()).isEqualTo(1);
        assertThat(result.items()).extracting(PointView::code).containsExactly("P-SEARCH-TEMP");
    }

    @Test
    void dictionaries_shouldReturnTagDefsAndUnits() {
        assertThat(tagSemanticService.tagDefs(PROJECT_ID, "POINT"))
                .extracting(view -> view.name())
                .contains("sensor", "temp", "supply");
        assertThat(tagSemanticService.tagDefs(PROJECT_ID, "EQUIP"))
                .extracting(view -> view.name())
                .contains("fan")
                .doesNotContain("temp");
        assertThat(dictionaryService.units()).extracting(view -> view.code()).contains("degC", "kWh");
    }

    @Test
    void createPoint_viaApi_shouldReturnSemanticKeyAndStringId() throws Exception {
        mockMvc.perform(post("/api/v1/points")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "code", "P-API",
                                "name", "接口点位",
                                "spaceId", "10",
                                "sourceType", "FIELD",
                                "valueType", "ANALOG",
                                "fieldDeviceId", "7001",
                                "address", Map.of("objectType", "ANALOG_INPUT", "objectInstance", 3),
                                "unit", "degC",
                                "markers", List.of("supply", "air", "temp", "sensor")))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isString())
                .andExpect(jsonPath("$.semanticKey").value("supply-air-temp-sensor"))
                .andExpect(jsonPath("$.brickClass").value("Supply_Air_Temperature_Sensor"));
    }

    @Test
    void updatePointTags_viaApi_shouldRecomputeSemanticKey() throws Exception {
        PointView point = pointService.create(PROJECT_ID,
                fieldCommand("P-API-TAGS", 10L, null, List.of("supply", "air", "temp", "sensor")));

        mockMvc.perform(put("/api/v1/points/" + point.id() + "/tags")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "markers", List.of("return", "air", "temp", "sensor")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.semanticKey").value("return-air-temp-sensor"));
    }

    @Test
    void listTagDefsAndUnits_viaApi_shouldReturnDictionaries() throws Exception {
        mockMvc.perform(get("/api/v1/tag-defs").param("appliesTo", "POINT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.name == 'temp')]").isNotEmpty());
        mockMvc.perform(get("/api/v1/units"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.code == 'degC')]").isNotEmpty());
    }

    private PointCommand fieldCommand(String code, Long spaceId, Long equipId, List<String> markers) {
        return new PointCommand(code, code, equipId, spaceId, PointSourceType.FIELD, PointValueType.ANALOG,
                7001L, address(), null, null, "degC", 1, null, null, null, AcquireMode.POLL, 60, 0.1, 900,
                false, null, markers, null, true, null);
    }

    private PointCommand virtualCommand(String code, String expression, Integer version) {
        return new PointCommand(code, code, null, 10L, PointSourceType.VIRTUAL, PointValueType.ANALOG,
                null, null, expression, null, "degC", 1, null, null, null, null, null, null, null,
                false, null, List.of(), null, true, version);
    }

    private static Map<String, Object> address() {
        return Map.of("objectType", "ANALOG_INPUT", "objectInstance", 1);
    }

    private void insertProject(long id, String code, String name) {
        jdbcTemplate.update("INSERT INTO project (id, code, name, timezone, status, created_at, updated_at, version) "
                        + "VALUES (?, ?, ?, 'Asia/Shanghai', 'ACTIVE', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0)",
                id, code, name);
    }

    private void insertSpace(long id, long projectId, Long parentId, String type, String path, int depth) {
        jdbcTemplate.update("INSERT INTO space (id, project_id, parent_id, type, code, name, path, depth, version, "
                        + "deleted) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0, FALSE)",
                id, projectId, parentId, type, "S-" + id, "空间" + id, path, depth);
    }

    /** 点位引用的通信设备必须真实存在（不变量 8）：网关 7000 / 通道 7002 / 设备 7001。 */
    private void insertTopology() {
        jdbcTemplate.update("INSERT INTO gateway (id, project_id, code, name, config_version, enabled, version, "
                + "deleted) VALUES (7000, ?, 'gw-test', '测试网关', 1, TRUE, 0, FALSE)", PROJECT_ID);
        jdbcTemplate.update("INSERT INTO channel (id, project_id, gateway_id, name, protocol, params, enabled, "
                        + "version, deleted) VALUES (7002, ?, 7000, '测试通道', 'BACNET_IP', "
                        + "JSON '{\"udpPort\":47808}', TRUE, 0, FALSE)", PROJECT_ID);
        jdbcTemplate.update("INSERT INTO field_device (id, project_id, channel_id, name, address, enabled, version, "
                        + "deleted) VALUES (7001, ?, 7002, '测试设备', JSON '{\"deviceInstance\":1001}', TRUE, 0, FALSE)",
                PROJECT_ID);
    }

    private void signIn(long userId) {
        Instant now = Instant.now();
        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "HS256")
                .subject(Long.toString(userId))
                .issuedAt(now)
                .expiresAt(now.plusSeconds(600))
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt, List.of(), "test"));
    }
}
