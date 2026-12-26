package com.bms.platform.asset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bms.platform.asset.api.AssetErrorCode;
import com.bms.platform.asset.app.ChannelCommand;
import com.bms.platform.asset.app.ChannelService;
import com.bms.platform.asset.app.FieldDeviceCommand;
import com.bms.platform.asset.app.FieldDeviceService;
import com.bms.platform.asset.app.GatewayCommand;
import com.bms.platform.asset.app.GatewayService;
import com.bms.platform.asset.app.PointCommand;
import com.bms.platform.asset.app.PointService;
import com.bms.platform.asset.app.view.ChannelView;
import com.bms.platform.asset.app.view.FieldDeviceView;
import com.bms.platform.asset.app.view.GatewayView;
import com.bms.platform.asset.app.view.PointView;
import com.bms.platform.asset.domain.AcquireMode;
import com.bms.platform.asset.domain.ChannelProtocol;
import com.bms.platform.asset.domain.PointSourceType;
import com.bms.platform.asset.domain.PointValueType;
import com.bms.platform.asset.infra.security.ClientCertificateGatewayIdentity;
import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.tenant.TenantContext;
import com.bms.platform.shared.web.PageParams;
import com.bms.platform.shared.web.PageResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigInteger;
import java.security.Principal;
import java.security.PublicKey;
import java.security.cert.CertificateEncodingException;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
 * T14 验收（H2）：
 * <ul>
 *   <li>领域不变量 9：网关下通道 / 通信设备 / 点位的任何变更都让 config_version 加 1，并写入配置变更通知；</li>
 *   <li>网关配置接口只能拉取自己的配置（客户端证书识别网关，未注册证书返回 401）；</li>
 *   <li>点位按 gatewayId 过滤；删除网关 / 通道 / 通信设备时下级非空返回 422；</li>
 *   <li>设备自动发现结果只能人工采纳一次，采纳后生成通信设备与点位。</li>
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
class GatewayTopologyIntegrationTest {

    private static final long PROJECT_ID = 1L;

    private static final long OTHER_PROJECT_ID = 2L;

    private static final long USER_ID = 1001L;

    private static final byte[] CERT_A = "gateway-cert-a".getBytes(java.nio.charset.StandardCharsets.UTF_8);

    private static final byte[] CERT_B = "gateway-cert-b".getBytes(java.nio.charset.StandardCharsets.UTF_8);

    @Autowired
    private GatewayService gatewayService;

    @Autowired
    private ChannelService channelService;

    @Autowired
    private FieldDeviceService fieldDeviceService;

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
        insertProject(PROJECT_ID, "p1", "项目一");
        insertProject(OTHER_PROJECT_ID, "p2", "项目二");
        TenantContext.set(PROJECT_ID, USER_ID);
        signIn(USER_ID);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
    }

    @Test
    void anyTopologyChange_shouldIncrementGatewayConfigVersion() {
        GatewayView gateway = createGateway("gw-1", CERT_A);
        assertThat(gateway.configVersion()).isEqualTo(1);

        ChannelView channel = createChannel(gateway.id());
        assertThat(configVersion(gateway.id())).isEqualTo(2);

        channelService.update(PROJECT_ID, channel.id(), new ChannelCommand(gateway.id(), "通道-改",
                ChannelProtocol.BACNET_IP, Map.of("udpPort", 47809), true));
        assertThat(configVersion(gateway.id())).isEqualTo(3);

        FieldDeviceView device = createDevice(channel.id());
        assertThat(configVersion(gateway.id())).isEqualTo(4);

        fieldDeviceService.update(PROJECT_ID, device.id(), new FieldDeviceCommand(channel.id(), "设备-改",
                Map.of("deviceInstance", 1002), null, null, 30, true));
        assertThat(configVersion(gateway.id())).isEqualTo(5);

        PointView point = createFieldPoint("P-1", device.id(), 0);
        assertThat(configVersion(gateway.id())).isEqualTo(6);

        pointService.update(PROJECT_ID, point.id(), new PointCommand("P-1", "改名", null, null,
                PointSourceType.FIELD, PointValueType.ANALOG, device.id(),
                Map.of("objectType", "ANALOG_INPUT", "objectInstance", 0), null, null, null, null, null, null,
                null, AcquireMode.POLL, 10, null, null, false, null, List.of("sensor"), null, true, 0));
        assertThat(configVersion(gateway.id())).isEqualTo(7);

        pointService.updateTags(PROJECT_ID, point.id(), List.of("sensor", "temp"), null);
        assertThat(configVersion(gateway.id())).isEqualTo(8);

        pointService.delete(PROJECT_ID, point.id());
        assertThat(configVersion(gateway.id())).isEqualTo(9);

        fieldDeviceService.delete(PROJECT_ID, device.id());
        assertThat(configVersion(gateway.id())).isEqualTo(10);

        channelService.delete(PROJECT_ID, channel.id());
        assertThat(configVersion(gateway.id())).isEqualTo(11);

        List<Map<String, Object>> notifications = jdbcTemplate.queryForList(
                "SELECT topic, config_version, status FROM gateway_config_notification "
                        + "WHERE gateway_id = ? ORDER BY config_version", gateway.id());
        assertThat(notifications).hasSize(10);
        assertThat(notifications.get(0).get("topic")).isEqualTo("p1/gw-1/config");
        assertThat(((Number) notifications.get(0).get("config_version")).longValue()).isEqualTo(2L);
        assertThat(((Number) notifications.get(notifications.size() - 1).get("config_version")).longValue())
                .isEqualTo(11L);
        assertThat(notifications.get(0).get("status")).isEqualTo("PENDING");
    }

    @Test
    void gatewayConfig_shouldOnlyReturnOwnConfigByClientCertificate() throws Exception {
        GatewayView gatewayA = createGateway("gw-1", CERT_A);
        ChannelView channelA = createChannel(gatewayA.id());
        FieldDeviceView deviceA = createDevice(channelA.id());
        createFieldPoint("A-1", deviceA.id(), 0);

        GatewayView gatewayB = createGateway("gw-2", CERT_B);
        ChannelView channelB = createChannel(gatewayB.id());
        FieldDeviceView deviceB = createDevice(channelB.id());
        createFieldPoint("B-1", deviceB.id(), 1);

        mockMvc.perform(get("/gw-api/v1/config").param("version", "1")
                        .requestAttr(ClientCertificateGatewayIdentity.X509_ATTRIBUTE,
                                new X509Certificate[] {new FakeCertificate(CERT_A)}))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gateway.code").value("gw-1"))
                .andExpect(jsonPath("$.channels.length()").value(1))
                .andExpect(jsonPath("$.fieldDevices.length()").value(1))
                .andExpect(jsonPath("$.points.length()").value(1))
                .andExpect(jsonPath("$.points[0].fieldDeviceId").value(String.valueOf(deviceA.id())));

        mockMvc.perform(get("/gw-api/v1/config").param("version", "99")
                        .requestAttr(ClientCertificateGatewayIdentity.X509_ATTRIBUTE,
                                new X509Certificate[] {new FakeCertificate(CERT_B)}))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gateway.code").value("gw-2"))
                .andExpect(jsonPath("$.points[0].fieldDeviceId").value(String.valueOf(deviceB.id())));

        mockMvc.perform(get("/gw-api/v1/config").param("version", "1"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/gw-api/v1/config").param("version", "1")
                        .requestAttr(ClientCertificateGatewayIdentity.X509_ATTRIBUTE,
                                new X509Certificate[] {new FakeCertificate("unknown".getBytes(
                                        java.nio.charset.StandardCharsets.UTF_8))}))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void gatewayConfig_shouldExcludeDisabledPointsAndChannels() throws Exception {
        GatewayView gateway = createGateway("gw-1", CERT_A);
        ChannelView channel = createChannel(gateway.id());
        FieldDeviceView device = createDevice(channel.id());
        PointView point = createFieldPoint("A-1", device.id(), 0);

        jdbcTemplate.update("UPDATE point SET enabled = FALSE WHERE id = ?", point.id());

        mockMvc.perform(get("/gw-api/v1/config").param("version", "1")
                        .requestAttr(ClientCertificateGatewayIdentity.X509_ATTRIBUTE,
                                new X509Certificate[] {new FakeCertificate(CERT_A)}))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.points.length()").value(0));
    }

    @Test
    void listPoints_byGateway_shouldOnlyReturnGatewayPoints() {
        GatewayView gatewayA = createGateway("gw-1", CERT_A);
        ChannelView channelA = createChannel(gatewayA.id());
        FieldDeviceView deviceA = createDevice(channelA.id());
        createFieldPoint("A-1", deviceA.id(), 0);

        GatewayView gatewayB = createGateway("gw-2", CERT_B);
        ChannelView channelB = createChannel(gatewayB.id());
        FieldDeviceView deviceB = createDevice(channelB.id());
        createFieldPoint("B-1", deviceB.id(), 1);

        PageResult<PointView> result = pointService.list(PROJECT_ID, PageParams.of(1, 20, null), null, null,
                null, null, gatewayA.id(), null, null);
        assertThat(result.items()).extracting(PointView::code).containsExactly("A-1");
    }

    @Test
    void deleteTopology_withChildren_shouldReject() {
        GatewayView gateway = createGateway("gw-1", CERT_A);
        ChannelView channel = createChannel(gateway.id());
        FieldDeviceView device = createDevice(channel.id());
        createFieldPoint("A-1", device.id(), 0);

        assertThatThrownBy(() -> channelService.delete(PROJECT_ID, channel.id()))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(AssetErrorCode.CHANNEL_HAS_DEVICES));
        assertThatThrownBy(() -> fieldDeviceService.delete(PROJECT_ID, device.id()))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(AssetErrorCode.FIELD_DEVICE_HAS_POINTS));
        assertThatThrownBy(() -> gatewayService.delete(PROJECT_ID, gateway.id()))
                .isInstanceOfSatisfying(BizException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(AssetErrorCode.GATEWAY_HAS_CHANNELS));
    }

    @Test
    void adoptDiscoveryResults_shouldCreateFieldDeviceAndPointsOnce() throws Exception {
        GatewayView gateway = createGateway("gw-1", CERT_A);
        ChannelView channel = createChannel(gateway.id());
        long configVersionBefore = configVersion(gateway.id());

        jdbcTemplate.update("INSERT INTO discovery_result (id, project_id, gateway_id, req_id, device_instance, "
                        + "device_name, objects, adopted, discovered_at) VALUES (?, ?, ?, 'req-1', 3001, 'AHU-3', "
                        + "JSON '[{\"objectType\":\"ANALOG_INPUT\",\"objectInstance\":0,\"name\":\"送风温度\"},"
                        + "{\"objectType\":\"BINARY_OUTPUT\",\"objectInstance\":1,\"name\":\"风机启停\"}]', "
                        + "FALSE, CURRENT_TIMESTAMP)",
                9001L, PROJECT_ID, gateway.id());

        mockMvc.perform(post("/api/v1/discovery-results:adopt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "resultIds", List.of("9001"), "channelId", String.valueOf(channel.id())))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fieldDeviceIds.length()").value(1))
                .andExpect(jsonPath("$.pointIds.length()").value(2));

        Long devices = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM field_device WHERE channel_id = ?",
                Long.class, channel.id());
        assertThat(devices).isEqualTo(1L);
        Long points = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM point WHERE project_id = ?",
                Long.class, PROJECT_ID);
        assertThat(points).isEqualTo(2L);
        assertThat(jdbcTemplate.queryForObject("SELECT adopted FROM discovery_result WHERE id = 9001",
                Boolean.class)).isTrue();
        assertThat(configVersion(gateway.id())).isGreaterThan(configVersionBefore);

        mockMvc.perform(post("/api/v1/discovery-results:adopt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "resultIds", List.of("9001"), "channelId", String.valueOf(channel.id())))))
                .andExpect(status().isUnprocessableEntity());
    }

    private GatewayView createGateway(String code, byte[] certificate) {
        return gatewayService.create(PROJECT_ID, new GatewayCommand(code, code, null,
                ClientCertificateGatewayIdentity.fingerprintOf(certificate), true, null));
    }

    private ChannelView createChannel(long gatewayId) {
        return channelService.create(PROJECT_ID, new ChannelCommand(gatewayId, "BACnet-通道",
                ChannelProtocol.BACNET_IP, Map.of("udpPort", 47808), true));
    }

    private FieldDeviceView createDevice(long channelId) {
        return fieldDeviceService.create(PROJECT_ID, new FieldDeviceCommand(channelId, "AHU-1",
                Map.of("deviceInstance", 1001), "大金", "FX", 60, true));
    }

    private PointView createFieldPoint(String code, long fieldDeviceId, int objectInstance) {
        return pointService.create(PROJECT_ID, new PointCommand(code, code, null, null,
                PointSourceType.FIELD, PointValueType.ANALOG, fieldDeviceId,
                Map.of("objectType", "ANALOG_INPUT", "objectInstance", objectInstance),
                null, null, null, null, null, null, null, AcquireMode.POLL, 30, null, 900, false, null,
                List.of("sensor"), null, true, null));
    }

    private long configVersion(long gatewayId) {
        return gatewayService.get(PROJECT_ID, gatewayId).configVersion();
    }

    private void insertProject(long id, String code, String name) {
        jdbcTemplate.update("INSERT INTO project (id, code, name, timezone, status, created_at, updated_at, version) "
                        + "VALUES (?, ?, ?, 'Asia/Shanghai', 'ACTIVE', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0)",
                id, code, name);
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

    /** 只用于测试的最小 X509 证书：只有编码内容参与指纹计算。 */
    private static final class FakeCertificate extends X509Certificate {

        private final byte[] encoded;

        private FakeCertificate(byte[] encoded) {
            this.encoded = encoded.clone();
        }

        @Override
        public void checkValidity() {
        }

        @Override
        public void checkValidity(Date date) {
        }

        @Override
        public int getVersion() {
            return 3;
        }

        @Override
        public BigInteger getSerialNumber() {
            return BigInteger.ONE;
        }

        @Override
        public Principal getIssuerDN() {
            return null;
        }

        @Override
        public Principal getSubjectDN() {
            return null;
        }

        @Override
        public Date getNotBefore() {
            return new Date(0);
        }

        @Override
        public Date getNotAfter() {
            return new Date(Long.MAX_VALUE);
        }

        @Override
        public byte[] getTBSCertificate() {
            return encoded.clone();
        }

        @Override
        public byte[] getSignature() {
            return new byte[0];
        }

        @Override
        public String getSigAlgName() {
            return "SHA256withRSA";
        }

        @Override
        public String getSigAlgOID() {
            return "1.2.840.113549.1.1.11";
        }

        @Override
        public byte[] getSigAlgParams() {
            return null;
        }

        @Override
        public boolean[] getIssuerUniqueID() {
            return null;
        }

        @Override
        public boolean[] getSubjectUniqueID() {
            return null;
        }

        @Override
        public boolean[] getKeyUsage() {
            return null;
        }

        @Override
        public int getBasicConstraints() {
            return -1;
        }

        @Override
        public byte[] getEncoded() throws CertificateEncodingException {
            return encoded.clone();
        }

        @Override
        public void verify(PublicKey key) {
        }

        @Override
        public void verify(PublicKey key, String sigProvider) {
        }

        @Override
        public String toString() {
            return "FakeCertificate";
        }

        @Override
        public PublicKey getPublicKey() {
            return null;
        }

        @Override
        public Set<String> getCriticalExtensionOIDs() {
            return Set.of();
        }

        @Override
        public Set<String> getNonCriticalExtensionOIDs() {
            return Set.of();
        }

        @Override
        public byte[] getExtensionValue(String oid) {
            return null;
        }

        @Override
        public boolean hasUnsupportedCriticalExtension() {
            return false;
        }
    }
}
