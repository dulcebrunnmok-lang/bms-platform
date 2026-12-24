package com.bms.platform.asset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bms.platform.asset.app.PointCommand;
import com.bms.platform.asset.app.PointExcelService;
import com.bms.platform.asset.app.PointService;
import com.bms.platform.asset.app.view.PointView;
import com.bms.platform.asset.domain.AcquireMode;
import com.bms.platform.asset.domain.PointSourceType;
import com.bms.platform.asset.domain.PointValueType;
import com.bms.platform.shared.tenant.TenantContext;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * T15 验收（H2）：
 * <ul>
 *   <li>两阶段导入：校验报告逐行给出（行号、字段、原因），确认后才写入点位；</li>
 *   <li>5 万行校验在 60 秒内完成；</li>
 *   <li>导出的 Excel 表头与导入模板一致，可直接回填导入；</li>
 *   <li>标签推荐基于 tag_name_rule，只返回建议、不写入点位。</li>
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
class PointImportIntegrationTest {

    private static final long PROJECT_ID = 1L;

    private static final long USER_ID = 1001L;

    private static final long SPACE_ID = 10L;

    private static final long FIELD_DEVICE_ID = 7001L;

    private static final MediaType XLSX =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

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
                + "VALUES (?, 'p1', '项目一', 'Asia/Shanghai', 'ACTIVE', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0)",
                PROJECT_ID);
        jdbcTemplate.update("INSERT INTO space (id, project_id, type, code, name, path, depth, version, deleted) "
                + "VALUES (?, ?, 'SITE', 'SITE-1', '园区', '/10/', 1, 0, FALSE)", SPACE_ID, PROJECT_ID);
        jdbcTemplate.update("INSERT INTO gateway (id, project_id, code, name, config_version, enabled, version, "
                + "deleted) VALUES (7000, ?, 'gw-test', '测试网关', 1, TRUE, 0, FALSE)", PROJECT_ID);
        jdbcTemplate.update("INSERT INTO channel (id, project_id, gateway_id, name, protocol, params, enabled, "
                        + "version, deleted) VALUES (7002, ?, 7000, '测试通道', 'BACNET_IP', "
                        + "JSON '{\"udpPort\":47808}', TRUE, 0, FALSE)", PROJECT_ID);
        jdbcTemplate.update("INSERT INTO field_device (id, project_id, channel_id, name, address, enabled, version, "
                        + "deleted) VALUES (?, ?, 7002, '测试设备', JSON '{\"deviceInstance\":1001}', TRUE, 0, FALSE)",
                FIELD_DEVICE_ID, PROJECT_ID);
        TenantContext.set(PROJECT_ID, USER_ID);
        signIn(USER_ID);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
    }

    @Test
    void twoPhaseImport_shouldReportRowErrorsThenCommitValidRows() throws Exception {
        List<Map<String, String>> rows = List.of(
                validRow("IMP-1", 0),
                validRow("IMP-1", 1));
        byte[] file = workbook(rows);

        MvcResult result = mockMvc.perform(multipart("/api/v1/points:batch-import")
                        .file(new MockMultipartFile("file", "points.xlsx", XLSX.toString(), file)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.validCount").value(1))
                .andExpect(jsonPath("$.invalidCount").value(1))
                .andExpect(jsonPath("$.errors[0].row").value(3))
                .andExpect(jsonPath("$.errors[0].field").value("code"))
                .andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        String token = body.get("importToken").asText();

        mockMvc.perform(post("/api/v1/points:batch-import-commit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("importToken", token))))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.taskId").isString());

        Long imported = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM point WHERE project_id = ? AND code = 'IMP-1'",
                Long.class, PROJECT_ID);
        assertThat(imported).isEqualTo(1L);

        mockMvc.perform(post("/api/v1/points:batch-import-commit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("importToken", token))))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void validateImport_whenRowInvalid_shouldReportFieldReasons() throws Exception {
        Map<String, String> invalid = new LinkedHashMap<>(validRow("IMP-ERR", 2));
        invalid.put("name", "");
        invalid.put("unit", "not-a-unit");
        invalid.put("precision", "99");
        byte[] file = workbook(List.of(invalid));

        mockMvc.perform(multipart("/api/v1/points:batch-import")
                        .file(new MockMultipartFile("file", "points.xlsx", XLSX.toString(), file)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.invalidCount").value(1))
                .andExpect(jsonPath("$.errors[?(@.field == 'name')]").isNotEmpty())
                .andExpect(jsonPath("$.errors[?(@.field == 'unit')]").isNotEmpty())
                .andExpect(jsonPath("$.errors[?(@.field == 'precision')]").isNotEmpty());
    }

    @Test
    void export_shouldContainHeaderAndPoints() throws Exception {
        createPoint("EXP-1", "AHU01 送风温度");

        MvcResult result = mockMvc.perform(get("/api/v1/points:export"))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(result.getResponse().getContentType()).startsWith(XLSX.toString());

        try (Workbook workbook = new XSSFWorkbook(new ByteArrayInputStream(result.getResponse().getContentAsByteArray()))) {
            Sheet sheet = workbook.getSheetAt(0);
            DataFormatter formatter = new DataFormatter();
            assertThat(formatter.formatCellValue(sheet.getRow(0).getCell(0))).isEqualTo("code");
            assertThat(formatter.formatCellValue(sheet.getRow(0).getCell(1))).isEqualTo("name");
            Row dataRow = sheet.getRow(1);
            assertThat(formatter.formatCellValue(dataRow.getCell(0))).isEqualTo("EXP-1");
        }
    }

    @Test
    void suggestTags_shouldRecommendMarkersWithoutWritingPoint() throws Exception {
        PointView point = createPoint("SUG-1", "AHU01 送风温度");

        mockMvc.perform(post("/api/v1/points/tag-suggestions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("pointIds",
                                List.of(Long.toString(point.id()))))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].pointId").value(Long.toString(point.id())))
                .andExpect(jsonPath("$[0].suggestedMarkers[?(@ == 'supply')]").isNotEmpty())
                .andExpect(jsonPath("$[0].confidence").value(0.95));

        assertThat(jdbcTemplate.queryForObject("SELECT markers FROM point WHERE id = ?", Object.class, point.id()))
                .isNull();
    }

    @Test
    void validate50kRows_shouldFinishWithin60Seconds() throws Exception {
        int total = 50_000;
        List<Map<String, String>> rows = new ArrayList<>(total);
        for (int i = 0; i < total; i++) {
            rows.add(validRow("PERF-" + i, i % 1000));
        }
        byte[] file = workbook(rows);

        Instant start = Instant.now();
        mockMvc.perform(multipart("/api/v1/points:batch-import")
                        .file(new MockMultipartFile("file", "points.xlsx", XLSX.toString(), file)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(total))
                .andExpect(jsonPath("$.validCount").value(total))
                .andExpect(jsonPath("$.invalidCount").value(0));
        Duration elapsed = Duration.between(start, Instant.now());
        assertThat(elapsed).isLessThan(Duration.ofSeconds(60));
    }

    private PointView createPoint(String code, String name) {
        return pointService.create(PROJECT_ID, new PointCommand(code, name, null, SPACE_ID,
                PointSourceType.FIELD, PointValueType.ANALOG, FIELD_DEVICE_ID,
                Map.of("objectType", "ANALOG_INPUT", "objectInstance", 0), null, null, null, null, null, null,
                null, AcquireMode.POLL, 60, null, 900, false, null, null, null, true, null));
    }

    private static Map<String, String> validRow(String code, int objectInstance) {
        Map<String, String> row = new LinkedHashMap<>();
        row.put("code", code);
        row.put("name", "AHU 送风温度 " + code);
        row.put("sourceType", "FIELD");
        row.put("valueType", "ANALOG");
        row.put("fieldDeviceId", Long.toString(FIELD_DEVICE_ID));
        row.put("spaceId", Long.toString(SPACE_ID));
        row.put("address", "{\"objectType\":\"ANALOG_INPUT\",\"objectInstance\":" + objectInstance + "}");
        row.put("unit", "degC");
        row.put("precision", "1");
        row.put("acquireMode", "POLL");
        row.put("pollS", "60");
        row.put("heartbeatS", "900");
        row.put("writable", "false");
        row.put("markers", "supply,air,temp,sensor");
        row.put("enabled", "true");
        return row;
    }

    /** 按导入/导出统一表头生成 .xlsx。 */
    private static byte[] workbook(List<Map<String, String>> rows) throws Exception {
        try (SXSSFWorkbook workbook = new SXSSFWorkbook(200)) {
            Sheet sheet = workbook.createSheet("points");
            Row header = sheet.createRow(0);
            for (int i = 0; i < PointExcelService.COLUMNS.size(); i++) {
                header.createCell(i).setCellValue(PointExcelService.COLUMNS.get(i));
            }
            int rowIndex = 1;
            for (Map<String, String> row : rows) {
                Row excelRow = sheet.createRow(rowIndex++);
                for (int i = 0; i < PointExcelService.COLUMNS.size(); i++) {
                    excelRow.createCell(i).setCellValue(row.getOrDefault(PointExcelService.COLUMNS.get(i), ""));
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            workbook.write(out);
            workbook.dispose();
            return out.toByteArray();
        }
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
